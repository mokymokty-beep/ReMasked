// Copyright 2023-2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

package org.citra.citra_emu.features.settings.model

import org.citra.citra_emu.features.settings.SettingKeys

enum class FloatSetting(
    override val key: String,
    override val section: String,
    override val defaultValue: Float
) : AbstractFloatSetting {
    LARGE_SCREEN_PROPORTION(SettingKeys.large_screen_proportion(), Settings.SECTION_LAYOUT, 2.25f),
    SECOND_SCREEN_OPACITY(
        SettingKeys.custom_second_layer_opacity(),
        Settings.SECTION_RENDERER,
        100f
    ),
    BACKGROUND_RED(SettingKeys.bg_red(), Settings.SECTION_RENDERER, 0f),
    BACKGROUND_BLUE(SettingKeys.bg_blue(), Settings.SECTION_RENDERER, 0f),
    BACKGROUND_GREEN(SettingKeys.bg_green(), Settings.SECTION_RENDERER, 0f),
    SHADER_UNIFORM_SLOT_0(SettingKeys.shader_uniform_slot_0(), Settings.SECTION_RENDERER, 1.0f),
    SHADER_UNIFORM_SLOT_1(SettingKeys.shader_uniform_slot_1(), Settings.SECTION_RENDERER, 1.1f),
    SHADER_UNIFORM_SLOT_2(SettingKeys.shader_uniform_slot_2(), Settings.SECTION_RENDERER, 0.2f),
    SHADER_UNIFORM_SLOT_3(SettingKeys.shader_uniform_slot_3(), Settings.SECTION_RENDERER, 0.3f);

    override var float: Float = defaultValue

    override val valueAsString: String
        get() = float.toString()

    override val isRuntimeEditable: Boolean
        get() {
            for (setting in NOT_RUNTIME_EDITABLE) {
                if (setting == this) {
                    return false
                }
            }
            return true
        }

    companion object {
        private val NOT_RUNTIME_EDITABLE = emptyList<FloatSetting>()

        fun from(key: String): FloatSetting? = FloatSetting.values().firstOrNull { it.key == key }

        fun clear() = FloatSetting.values().forEach { it.float = it.defaultValue }
    }
}
