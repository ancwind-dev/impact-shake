-- Fake game API for ShakeSim.lua (loaded first, then the mod's Lua, then ShakeSim.lua).
-- Only what the mod uses; IsoCamera is the real, agent-patched one.

ImpactShakeSim = {}
local S = ImpactShakeSim

local nowMs = 1000000
local handlers = {}

Events = setmetatable({}, { __index = function(t, name)
    local event = { Add = function(fn)
        handlers[name] = handlers[name] or {}
        table.insert(handlers[name], fn)
    end }
    rawset(t, name, event)
    return event
end })

function S.fire(name, a, b, c, d)
    for _, fn in ipairs(handlers[name] or {}) do fn(a, b, c, d) end
end

function S.frames(n)
    for _ = 1, n do
        nowMs = nowMs + 16
        S.fire("OnRenderTick")
    end
end

function require() end
function getText(key) return key end
function getTimestampMs() return nowMs end
function isGamePaused() return false end
S.gameSpeed = 1
function getGameSpeed() return S.gameSpeed end
function ZombRandFloat(a, b) return a + (b - a) * 0.37 end
function instanceof(obj, name) return type(obj) == "table" and obj.__class == name end

-- Options > Mods: S.options[id] overrides, nil = the mod's default
S.options = {}
PZAPI = { ModOptions = { create = function(_, id, name)
    local o = {}
    for _, m in ipairs({ "addTickBox", "addSlider", "addSeparator", "addTitle", "addDescription" }) do
        o[m] = function() end
    end
    o.getOption = function(_, optionId)
        return { getValue = function() return S.options[optionId] end }
    end
    return o
end } }

local health = 100
S.dead = false
function S.addHealth(d) health = health + d end

local function makePlayer(isLocal)
    local p = { __class = "IsoPlayer" }
    function p:isLocalPlayer() return isLocal end
    function p:getPlayerNum() return 0 end
    function p:isDead() return S.dead end
    function p:isAsleep() return false end
    function p:isDoShove() return false end
    function p:getForwardDirection()
        return { getX = function() return 0.6 end, getY = function() return 0.8 end }
    end
    function p:getBodyDamage()
        return { getOverallBodyHealth = function() return health end }
    end
    function p:setHaloNote() end
    return p
end
S.player = makePlayer(true)
S.remotePlayer = makePlayer(false)

function getSpecificPlayer(index)
    if index == 0 then return S.player end
    return nil
end

local function weapon(ranged, soundRadius, projectiles, ammo)
    return {
        isRanged = function() return ranged end,
        getSoundRadius = function() return soundRadius end,
        getProjectileCount = function() return projectiles end,
        getAmmoType = function() return ammo and { getItemKey = function() return ammo end } or nil end,
    }
end
S.shotgun = weapon(true, 200, 5)
S.pistol = weapon(true, 100, 1, "Base.Bullets9mm")
S.pistol45 = weapon(true, 70, 1, "Base.Bullets45")
S.quiet45 = weapon(true, 20, 1, "Base.Bullets45") -- a mod's suppressed gun
S.loud45 = weapon(true, 150, 1, "Base.Bullets45") -- a mod's loud gun
S.gun150 = weapon(true, 150, 1, "Base.556Bullets")
S.capGun = weapon(true, 30, 1, "Base.CapGunCap")
S.oddGun = weapon(true, 100, 1, nil) -- a mod's gun without an ammo type
S.pistol44 = weapon(true, 120, 1, "Base.Bullets44")
S.axe = weapon(false, 20, 1)
