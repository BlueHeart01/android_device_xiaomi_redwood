/*
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dirac

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.lineageos.settings.R

/**
 * Static catalog of Xiaomi acoustic assets, GEQ presets, scenarios, and SoundID profiles.
 */
object MiSoundCatalog {

    data class EqPresetSpec(
        val index: Int,
        @StringRes val labelRes: Int,
        @DrawableRes val imageRes: Int,
    )

    data class HeadsetModel(
        val id: Int,
        @StringRes val labelRes: Int,
        @DrawableRes val drawableRes: Int,
    )

    data class ScenarioOption(
        val id: Int,
        @StringRes val labelRes: Int,
    )

    data class SoundIdOption(
        val id: Int,
        @StringRes val labelRes: Int,
    )

    val EQ_BAND_FREQUENCIES = listOf(
        "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    )

    val GEQ_PRESETS = listOf(
        EqPresetSpec(0, R.string.misound_eq_custom, R.drawable.dax_geq_custom),
        EqPresetSpec(1, R.string.dirac_preset_rock, R.drawable.dax_geq_rock),
        EqPresetSpec(2, R.string.dirac_preset_jazz, R.drawable.dax_geq_jazz),
        EqPresetSpec(3, R.string.dirac_preset_pop, R.drawable.dax_geq_pop),
        EqPresetSpec(4, R.string.dirac_preset_classical, R.drawable.dax_geq_classical),
        EqPresetSpec(5, R.string.dirac_preset_hiphop, R.drawable.dax_geq_hiphop),
        EqPresetSpec(6, R.string.dirac_preset_blues, R.drawable.dax_geq_blues),
        EqPresetSpec(7, R.string.dirac_preset_electronic, R.drawable.dax_geq_electronic),
        EqPresetSpec(8, R.string.dirac_preset_metal, R.drawable.dax_geq_metal),
    )

    val SCENARIOS = listOf(
        ScenarioOption(MiSoundController.SCENARIO_SMART, R.string.music_headset_scenario_intelligent),
        ScenarioOption(MiSoundController.SCENARIO_MUSIC, R.string.music_headset_scenario_music),
        ScenarioOption(MiSoundController.SCENARIO_MOVIE, R.string.music_headset_scenario_video),
        ScenarioOption(MiSoundController.SCENARIO_VOCAL, R.string.music_headset_scenario_vocal),
    )

    val SOUND_ID_PROFILES = listOf(
        SoundIdOption(MiSoundController.SOUND_ID_OFF, R.string.misound_soundid_off),
        SoundIdOption(MiSoundController.SOUND_ID_BALANCED, R.string.misound_soundid_balanced),
        SoundIdOption(MiSoundController.SOUND_ID_WARM, R.string.misound_soundid_warm),
        SoundIdOption(MiSoundController.SOUND_ID_CRYSTAL, R.string.misound_soundid_crystal),
        SoundIdOption(MiSoundController.SOUND_ID_STAGE, R.string.misound_soundid_stage),
    )

    val HEADSET_MODELS = listOf(
        HeadsetModel(0, R.string.dirac_headset_earbuds, R.drawable.music_headset_earbuds),
        HeadsetModel(28, R.string.dirac_headset_redmi_earphones, R.drawable.music_headset_redmi_earphones),
        HeadsetModel(29, R.string.dirac_headset_dual_driver_in_ear, R.drawable.music_headset_mi_dual_driver_in_ear_earphones),
        HeadsetModel(25, R.string.dirac_headset_piston_typec, R.drawable.music_headset_in_ear_typec),
        HeadsetModel(24, R.string.dirac_headset_ear_four, R.drawable.music_headset_in_ear_four_unit),
        HeadsetModel(14, R.string.dirac_headset_in_ear_pro, R.drawable.music_headset_in_ear_pro),
        HeadsetModel(12, R.string.dirac_headset_in_ear, R.drawable.music_headset_in_ear),
        HeadsetModel(13, R.string.dirac_headset_capsule, R.drawable.music_headset_capsule),
        HeadsetModel(18, R.string.dirac_headset_half_in_ear, R.drawable.music_headset_half_in_ear),
        HeadsetModel(19, R.string.dirac_headset_in_ear2, R.drawable.music_headset_in_ear2),
        HeadsetModel(16, R.string.dirac_headset_reduction_noise, R.drawable.music_headset_reduction_noise),
        HeadsetModel(17, R.string.dirac_headset_cancelling, R.drawable.music_headset_noise_cancelling),
        HeadsetModel(26, R.string.dirac_headset_bluetooth_collar, R.drawable.music_headset_bluetooth_collar),
        HeadsetModel(27, R.string.dirac_headset_bluetooth_linefree, R.drawable.music_headset_bluetooth_linefree),
        HeadsetModel(15, R.string.dirac_headset_comfort, R.drawable.music_headset_comfort),
        HeadsetModel(9, R.string.dirac_headset_general_inear, R.drawable.music_headset_headset),
        HeadsetModel(8, R.string.dirac_headset_piston_standard, R.drawable.music_headset_standard),
        HeadsetModel(4, R.string.dirac_headset_piston_basic, R.drawable.music_headset_basic),
        HeadsetModel(10, R.string.dirac_headset_piston_youth, R.drawable.music_headset_youth),
        HeadsetModel(11, R.string.dirac_headset_piston_color, R.drawable.music_headset_piston_color),
        HeadsetModel(5, R.string.dirac_headset_piston_2, R.drawable.music_headset_piston_2),
        HeadsetModel(2, R.string.dirac_headset_piston_1, R.drawable.music_headset_piston_1),
        HeadsetModel(1, R.string.dirac_headset_in_ear_2013, R.drawable.music_headset_in_ear_2013),
        HeadsetModel(20, R.string.dirac_headset_earphone_basic, R.drawable.music_headset_india_earphones_basic),
        HeadsetModel(21, R.string.dirac_headset_earphone, R.drawable.music_headset_india_earphones),
    )

    fun findHeadset(id: Int): HeadsetModel =
        HEADSET_MODELS.firstOrNull { it.id == id } ?: HEADSET_MODELS.first()
}
