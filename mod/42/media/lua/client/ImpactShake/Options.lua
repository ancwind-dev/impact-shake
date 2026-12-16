-- ImpactShake: settings in Options > Mods (PZAPI.ModOptions, Build 42).
-- Every player sets these for themselves; nothing here is synced in multiplayer.

require "PZAPI/ModOptions"

ImpactShake = ImpactShake or {}
local IS = ImpactShake

IS.MOD_ID = "ImpactShake"

-- id -> default; the sliders are percents
IS.Defaults = {
    enabled = true,
    intensity = 100,
    shots = true,
    shotsStrength = 100,
    recoil = true,
    melee = true,
    meleeStrength = 100,
    damage = true,
    damageStrength = 100,
}

local options = nil

local function createOptions()
    if not (PZAPI and PZAPI.ModOptions) then return end
    local d = IS.Defaults
    options = PZAPI.ModOptions:create(IS.MOD_ID, getText("IGUI_ImpactShake_Title"))

    options:addTickBox("enabled", getText("IGUI_ImpactShake_Enabled"), d.enabled, getText("IGUI_ImpactShake_Enabled_tooltip"))
    options:addSlider("intensity", getText("IGUI_ImpactShake_Intensity"), 0, 200, 5, d.intensity, getText("IGUI_ImpactShake_Intensity_tooltip"))

    options:addSeparator()
    options:addTickBox("shots", getText("IGUI_ImpactShake_Shots"), d.shots, getText("IGUI_ImpactShake_Shots_tooltip"))
    options:addSlider("shotsStrength", getText("IGUI_ImpactShake_Strength"), 0, 200, 5, d.shotsStrength)
    options:addTickBox("recoil", getText("IGUI_ImpactShake_Recoil"), d.recoil, getText("IGUI_ImpactShake_Recoil_tooltip"))

    options:addSeparator()
    options:addTickBox("melee", getText("IGUI_ImpactShake_Melee"), d.melee, getText("IGUI_ImpactShake_Melee_tooltip"))
    options:addSlider("meleeStrength", getText("IGUI_ImpactShake_Strength"), 0, 200, 5, d.meleeStrength)

    options:addSeparator()
    options:addTickBox("damage", getText("IGUI_ImpactShake_Damage"), d.damage, getText("IGUI_ImpactShake_Damage_tooltip"))
    options:addSlider("damageStrength", getText("IGUI_ImpactShake_Strength"), 0, 200, 5, d.damageStrength)
end

createOptions()

--- Current value of a setting (saved value from Options > Mods, or the default).
function IS.get(id)
    if options then
        local option = options:getOption(id)
        if option and option.getValue then
            local value = option:getValue()
            if value ~= nil then return value end
        end
    end
    return IS.Defaults[id]
end

--- A percent slider as a multiplier: 100 -> 1.0
function IS.getScale(id)
    local value = tonumber(IS.get(id)) or 100
    if value < 0 then value = 0 end
    return value / 100
end
