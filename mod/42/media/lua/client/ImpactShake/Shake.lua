-- ImpactShake: camera shake on gunshots, melee hits and damage taken.
--
-- How it moves the camera: PlayerCamera.deferedX/deferedY is an offset (in tiles) that the renderer
-- adds to the camera's centre. Lua cannot reach it in vanilla, so the mod comes with a small Java
-- agent (java/ in the repository) that adds IsoCamera.getShakeOffsetX/Y and setShakeOffset while the
-- game loads. Without the agent ("camera patch") the mod does nothing and says so once.
--
-- The shake itself is "trauma" based: events add trauma (0..1), it fades over time, and the offset is
-- trauma^2 times smooth noise, so small hits are subtle and big ones are strong. Gunshots also add
-- a short kick back from the facing direction.
--
-- Only our own share of the offset is changed: other mods writing the same offset (e.g. Viewbob)
-- keep theirs.

require "ImpactShake/Options"

local IS = ImpactShake

IS.PATCH_VERSION = 1

-- Tuning (tiles, seconds). Settings in Options > Mods scale the event strengths.
IS.Tuning = {
    maxOffset = 0.30,      -- offset at full trauma and 100% intensity
    traumaDecay = 1.6,     -- trauma lost per second
    kickDecay = 14.0,      -- how fast the recoil kick returns (exponential, per second)
    maxKick = 0.35,        -- cap for the accumulated recoil kick
    shotTrauma = 0.40,     -- trauma per shot of a "normal" gun (factor 1)
    shotKick = 0.10,       -- recoil kick per shot of a "normal" gun
    shotSoundRef = 130,    -- SoundRadius of a "normal" gun: pistol 100 -> softer, shotgun 200 -> stronger
    meleeTrauma = 0.35,    -- trauma per melee hit at damage ~1
    meleeMultiHitWindow = 150, -- ms: more targets hit by the same swing add only a part
    meleeMultiHitScale = 0.3,
    shoveScale = 0.5,
    damageMinDrop = 0.5,   -- health lost at once that counts as a hit (bleeding etc. stays below)
    damageTrauma = 0.25,
    damagePerHealth = 0.03,
    damageMaxTrauma = 0.7,
    maxFrameTime = 0.1,    -- s: longer frames (loading, alt-tab) are cut to this
}

local T = IS.Tuning
local MAX_PLAYERS = 4

-- per local player index
local states = {}
local patchState = nil -- nil = not checked yet, true = usable, false = missing/outdated
local warned = false

local function clamp(v, lo, hi)
    if v < lo then return lo end
    if v > hi then return hi end
    return v
end

local function newState()
    return {
        trauma = 0,
        time = 0,
        kickX = 0, kickY = 0,
        -- While we shake (active): baseX/Y = the offset without our shake (other mods' share),
        -- writtenX/Y = what the camera held right after our last write. The base is kept here and
        -- not recomputed from the camera, which stores floats: no rounding drift over time.
        active = false,
        baseX = 0, baseY = 0,
        writtenX = 0, writtenY = 0,
        phase = { ZombRandFloat(0, 6.283), ZombRandFloat(0, 6.283), ZombRandFloat(0, 6.283), ZombRandFloat(0, 6.283) },
        lastHealth = nil,
        lastMeleeMs = -100000,
        player = nil,
    }
end

local function getState(index)
    local st = states[index]
    if not st then
        st = newState()
        states[index] = st
    end
    return st
end

--- true if the camera patch is installed and current
function IS.isPatchInstalled()
    if patchState == nil then
        patchState = false
        if IsoCamera and IsoCamera.setShakeOffset and IsoCamera.getShakeOffsetX and IsoCamera.getImpactShakeVersion then
            local ok, version = pcall(IsoCamera.getImpactShakeVersion)
            patchState = ok and tonumber(version) ~= nil and tonumber(version) >= IS.PATCH_VERSION
        end
    end
    return patchState
end

local function isEnabled()
    return IS.get("enabled") and IS.getScale("intensity") > 0
end

--- Adds shake to a local player. amount: trauma 0..1 (1 = the strongest shake).
--- kickX/kickY (optional): extra directional push in tiles. Other mods may call this too.
function IS.addShake(playerIndex, amount, kickX, kickY)
    if not isEnabled() then return end
    local st = getState(playerIndex)
    if amount and amount > 0 then
        if st.trauma <= 0 then
            -- new shake: new random phases, so two shakes in a row do not look the same
            for i = 1, 4 do st.phase[i] = ZombRandFloat(0, 6.283) end
        end
        st.trauma = clamp(st.trauma + amount, 0, 1)
    end
    if kickX and kickY then
        st.kickX = st.kickX + kickX
        st.kickY = st.kickY + kickY
        local len = math.sqrt(st.kickX * st.kickX + st.kickY * st.kickY)
        if len > T.maxKick then
            st.kickX = st.kickX / len * T.maxKick
            st.kickY = st.kickY / len * T.maxKick
        end
    end
end

-- Offset without our shake. If someone else changed the camera offset since our last write,
-- their change is taken into the base.
local function updateBase(index, st)
    local curX = IsoCamera.getShakeOffsetX(index)
    local curY = IsoCamera.getShakeOffsetY(index)
    if not st.active then
        st.baseX, st.baseY = curX, curY
        return
    end
    if curX ~= st.writtenX then st.baseX = st.baseX + (curX - st.writtenX) end
    if curY ~= st.writtenY then st.baseY = st.baseY + (curY - st.writtenY) end
end

local function writeOffset(index, st, offX, offY)
    IsoCamera.setShakeOffset(index, st.baseX + offX, st.baseY + offY)
    st.writtenX = IsoCamera.getShakeOffsetX(index)
    st.writtenY = IsoCamera.getShakeOffsetY(index)
    st.active = true
end

-- Puts the camera back to the base offset and forgets the shake.
local function release(index, st)
    if st.active then
        updateBase(index, st)
        IsoCamera.setShakeOffset(index, st.baseX, st.baseY)
        st.active = false
    end
    st.trauma = 0
    st.kickX, st.kickY = 0, 0
end

local function localPlayerIndex(character)
    if not character or not instanceof(character, "IsoPlayer") then return nil end
    if not character:isLocalPlayer() then return nil end
    return character:getPlayerNum()
end

---------------------------------------------------------------------------------------------------
-- Events

-- Fires when an attack connects (the moment a gun fires; for melee also on a miss).
local function onWeaponSwingHitPoint(character, weapon)
    if not weapon or not weapon:isRanged() then return end
    if not IS.get("shots") then return end
    local index = localPlayerIndex(character)
    if not index then return end

    local scale = IS.getScale("shotsStrength")
    if scale <= 0 then return end
    -- louder guns hit harder: pistol ~0.8, rifle ~1.2, shotgun ~1.5; suppressed guns are soft
    local power = clamp((weapon:getSoundRadius() or T.shotSoundRef) / T.shotSoundRef, 0.5, 1.7)
    if (weapon:getProjectileCount() or 1) > 1 then power = power * 1.1 end

    local kickX, kickY = nil, nil
    if IS.get("recoil") then
        local dir = character:getForwardDirection()
        if dir then
            local kick = T.shotKick * power * scale
            kickX, kickY = -dir:getX() * kick, -dir:getY() * kick
        end
    end
    IS.addShake(index, T.shotTrauma * power * scale, kickX, kickY)
end

-- Fires for every character a weapon hits (also for bullets; those already shook on the shot).
local function onWeaponHitCharacter(attacker, target, weapon, damage)
    if weapon and weapon:isRanged() then return end
    if not IS.get("melee") then return end
    local index = localPlayerIndex(attacker)
    if not index then return end

    local scale = IS.getScale("meleeStrength")
    if scale <= 0 then return end
    local amount = T.meleeTrauma * clamp(0.5 + (tonumber(damage) or 1) * 0.5, 0.6, 1.6) * scale
    if attacker:isDoShove() then amount = amount * T.shoveScale end

    local st = getState(index)
    local now = getTimestampMs()
    if now - st.lastMeleeMs < T.meleeMultiHitWindow then
        amount = amount * T.meleeMultiHitScale
    end
    st.lastMeleeMs = now
    IS.addShake(index, amount)
end

-- Damage taken: watched as a sudden drop of health, so zombie hits, falls, car crashes and
-- weapon hits all count, while slow drains (bleeding, hunger) stay below the threshold.
local function checkDamage(index, player, st)
    local health = player:getBodyDamage():getOverallBodyHealth()
    local last = st.lastHealth
    st.lastHealth = health
    if not last or not IS.get("damage") then return end
    -- fast-forward or sleep: slow drains add up to big steps per frame, they are not hits
    if getGameSpeed() > 1 or player:isAsleep() then return end
    local drop = last - health
    if drop < T.damageMinDrop then return end
    local scale = IS.getScale("damageStrength")
    if scale <= 0 then return end
    IS.addShake(index, math.min(T.damageTrauma + drop * T.damagePerHealth, T.damageMaxTrauma) * scale)
end

---------------------------------------------------------------------------------------------------
-- Per frame

local lastMs = nil

local function updatePlayer(index, dt, enabled)
    local st = states[index]
    local player = getSpecificPlayer(index)

    if not player or player:isDead() then
        if st then
            release(index, st)
            st.lastHealth = nil
            st.player = nil
        end
        return
    end
    st = st or getState(index)
    if st.player ~= player then
        -- another character in this slot (respawn, new game): start clean
        release(index, st)
        st.lastHealth = nil
        st.player = player
    end

    checkDamage(index, player, st)

    if not enabled then
        release(index, st)
        return
    end
    if st.trauma <= 0 and st.kickX == 0 and st.kickY == 0 and not st.active then
        return -- nothing to do: the usual case, costs nothing
    end

    st.time = st.time + dt
    local amp = T.maxOffset * st.trauma * st.trauma * IS.getScale("intensity")
    local t, p = st.time, st.phase
    -- two sines per axis with unrelated frequencies (rad/s, ~7-11 Hz): smooth and not repeating
    local nx = math.sin(t * 47 + p[1]) * 0.6 + math.sin(t * 71 + p[2]) * 0.4
    local ny = math.sin(t * 43 + p[3]) * 0.6 + math.sin(t * 67 + p[4]) * 0.4
    local offX = amp * nx + st.kickX
    local offY = amp * ny + st.kickY

    st.trauma = math.max(0, st.trauma - T.traumaDecay * dt)
    local k = math.exp(-T.kickDecay * dt)
    st.kickX, st.kickY = st.kickX * k, st.kickY * k
    if math.abs(st.kickX) < 0.0005 and math.abs(st.kickY) < 0.0005 then st.kickX, st.kickY = 0, 0 end
    if st.trauma <= 0 and st.kickX == 0 and st.kickY == 0 then
        release(index, st) -- shake over: the camera goes back exactly where it was
        return
    end

    -- our shake on top of whatever others put there
    updateBase(index, st)
    writeOffset(index, st, offX, offY)
end

local function onRenderTick()
    if not IS.isPatchInstalled() then return end
    local now = getTimestampMs()
    local dt = lastMs and (now - lastMs) / 1000 or 0
    lastMs = now
    if isGamePaused() then return end -- keep the camera still while paused
    dt = clamp(dt, 0, T.maxFrameTime)

    local enabled = isEnabled()
    for index = 0, MAX_PLAYERS - 1 do
        updatePlayer(index, dt, enabled)
    end
end

local function onGameStart()
    lastMs = nil
    states = {}
    if IS.isPatchInstalled() then
        -- the cameras outlive a game session; make sure nothing of ours is left from the last one
        for index = 0, MAX_PLAYERS - 1 do
            IsoCamera.setShakeOffset(index, 0, 0)
        end
        print("ImpactShake: camera patch found, shake active")
        return
    end
    print("ImpactShake: camera patch is missing or outdated (see the mod's README); no shake")
    if not warned then
        warned = true
        local player = getSpecificPlayer(0)
        if player then
            player:setHaloNote(getText("IGUI_ImpactShake_NoPatch"), 255, 140, 60, 600)
        end
    end
end

--- Debug helper, from the Lua console: ImpactShake.test() or ImpactShake.test(1)
function IS.test(amount)
    IS.addShake(0, tonumber(amount) or 0.6)
end

Events.OnWeaponSwingHitPoint.Add(onWeaponSwingHitPoint)
Events.OnWeaponHitCharacter.Add(onWeaponHitCharacter)
Events.OnRenderTick.Add(onRenderTick)
Events.OnGameStart.Add(onGameStart)
