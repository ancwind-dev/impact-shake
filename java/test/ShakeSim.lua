-- Runs the mod's Lua (Options.lua, Shake.lua, loaded before this) against the real patched IsoCamera,
-- with a fake player and fake game functions. Started by AgentTest.java. Errors fail the build.
-- The stubs are set up in AgentTest before the mod files load: see STUBS there.

local S = ImpactShakeSim
local player, setHealth, fire, frames = S.player, S.setHealth, S.fire, S.frames

local function off() return IsoCamera.getShakeOffsetX(0), IsoCamera.getShakeOffsetY(0) end -- our shake
local function near(a, b) return math.abs(a - b) < 1e-4 end

fire("OnGameStart")
assert(ImpactShake.isPatchInstalled(), "patch not detected")
frames(5)
local x, y = off()
assert(x == 0 and y == 0, "camera moved without a reason")

-- another mod's offset must survive our shake
IsoCamera.SetDeferedXY(0.5, -0.25)

local function measure(what, n)
    local peak = 0
    for _ = 1, n do
        frames(1)
        local ox, oy = off()
        local d = math.max(math.abs(ox), math.abs(oy))
        if d > peak then peak = d end
    end
    return peak
end

-- shotgun shot
fire("OnWeaponSwingHitPoint", player, S.shotgun)
local shotPeak = measure("shot", 10)
assert(shotPeak > 0.02, "shot did not shake: " .. shotPeak)
assert(shotPeak < 0.6, "shot shakes far too much: " .. shotPeak)
frames(200) -- 3+ s
x, y = off()
assert(x == 0 and y == 0, "camera not back after shot: " .. x .. ", " .. y)

-- pistol is weaker than the shotgun
fire("OnWeaponSwingHitPoint", player, S.pistol)
local pistolPeak = measure("pistol", 10)
assert(pistolPeak > 0 and pistolPeak < shotPeak, "pistol " .. pistolPeak .. " vs shotgun " .. shotPeak)
frames(200)

-- .45: harder than the 9 mm, softer than the .44, though the game makes it the quietest of the three
local function peakOf(gun)
    fire("OnGameStart") -- every gun from the same point of the noise, or the peaks cannot be compared
    frames(1)
    fire("OnWeaponSwingHitPoint", player, gun)
    local peak = measure("gun", 10)
    frames(200)
    return peak
end
local peak9, peak45, peak44 = peakOf(S.pistol), peakOf(S.pistol45), peakOf(S.pistol44)
assert(peak9 < peak45 and peak45 < peak44, "9 mm " .. peak9 .. ", .45 " .. peak45 .. ", .44 " .. peak44)
assert(peakOf(S.quiet45) < peak9, "a suppressed .45 is not soft")
assert(near(peakOf(S.loud45), peakOf(S.gun150)), "a loud .45 was changed")
assert(peakOf(S.capGun) == 0, "a toy cap gun shook the camera")
assert(near(peakOf(S.oddGun), peak9), "a gun without an ammo type does not shake as usual")

-- melee swing that misses: no shake; a hit: shake
fire("OnWeaponSwingHitPoint", player, S.axe)
assert(measure("miss", 5) == 0, "melee miss shook")
fire("OnWeaponHitCharacter", player, {}, S.axe, 1.5)
assert(measure("melee", 10) > 0.01, "melee hit did not shake")
frames(200)

-- a remote player's shot does not shake our camera
fire("OnWeaponSwingHitPoint", S.remotePlayer, S.shotgun)
assert(measure("remote", 5) == 0, "remote shot shook")

-- bleeding (slow) does not shake, a zombie hit (sudden) does
for _ = 1, 30 do S.addHealth(-0.05); frames(1) end
x, y = off()
assert(x == 0 and y == 0, "bleeding shook")
-- fast-forward: big per-frame drains are not hits
S.gameSpeed = 4
for _ = 1, 10 do S.addHealth(-1); frames(1) end
x, y = off()
assert(x == 0 and y == 0, "fast-forward drain shook")
S.gameSpeed = 1
frames(1)
S.addHealth(-12)
assert(measure("damage", 10) > 0.01, "damage did not shake")
frames(200)

-- turned off in options: no shake
S.options.enabled = false
fire("OnWeaponSwingHitPoint", player, S.shotgun)
assert(measure("disabled", 10) == 0, "shook while disabled")
S.options.enabled = true

-- player dies mid-shake: our share is taken back at once
fire("OnWeaponSwingHitPoint", player, S.shotgun)
frames(3)
S.dead = true
frames(1)
x, y = off()
assert(x == 0 and y == 0, "camera not restored on death")

assert(near(IsoCamera.GetDeferedX(), 0.5) and near(IsoCamera.GetDeferedY(), -0.25), "the other mod's offset changed")

return string.format("shotgun peak %.3f, pistol peak %.3f tiles; 9 mm %.3f < .45 %.3f < .44 %.3f", shotPeak, pistolPeak, peak9, peak45, peak44)
