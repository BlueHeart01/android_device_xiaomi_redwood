/*
 * Copyright (C) 2018,2020 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.lineageos.settings.dirac;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.CompoundButton;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceFragment;
import androidx.preference.SwitchPreference;

import com.android.settingslib.widget.MainSwitchPreference;

import org.lineageos.settings.R;

public class DiracSettingsFragment extends PreferenceFragment implements
        OnPreferenceChangeListener, CompoundButton.OnCheckedChangeListener,
        DiracUtils.StateListener {

    private static final String TAG = "DiracSettingsFragment";
    private static final String PREF_ENABLE = "dirac_enable";
    private static final String PREF_OUTPUT = "dirac_output_mode";
    private static final String PREF_SPEAKER_PROFILE = "dirac_speaker_profile";
    private static final String PREF_HEADSET = "dirac_headset_pref";
    private static final String PREF_HIFI = "dirac_hifi_pref";
    private static final String PREF_HIFI_CATEGORY = "dirac_hifi";
    private static final String PREF_PRESET = "dirac_preset_pref";
    private static final String PREF_SCENE = "scenario_selection";
    private static final String PREF_SURROUND = "dirac_surround_pref";
    private static final int OUTPUT_SPEAKER = 1;
    // Scene linked to each preset: Xiaomi 15 Ultra, Music, Movie, Vocal, Speaker, Balanced
    private static final int[] PRESET_SCENES = {4, 1, 2, 3, 4, 4};

    private MainSwitchPreference mSwitchBar;

    private ListPreference mOutputMode;
    private ListPreference mSpeakerProfile;
    private ListPreference mHeadsetType;
    private ListPreference mPreset;
    private Preference mHifiCategory;
    private SwitchPreference mSurround;
    private SwitchPreference mHifi;
    private ListPreference mScenes;
    private DiracUtils mDiracUtils;
    private boolean mSupported;

    // True while we change the main switch from code, so it is not
    // treated as a user toggle.
    private boolean mIgnoreSwitch;

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        try {
            mDiracUtils = DiracUtils.getInstance(getActivity());
            mDiracUtils.migrateLegacyPrefsIfNeeded();
            mSupported = mDiracUtils.isDiracSupported();
        } catch (Exception e) {
            Log.d(TAG, "Dirac is not present in system", e);
            mSupported = false;
        }

        addPreferencesFromResource(R.xml.dirac_settings);

        // Find every preference first, so nothing is null when a
        // listener fires.
        mSwitchBar = (MainSwitchPreference) findPreference(PREF_ENABLE);
        mOutputMode = (ListPreference) findPreference(PREF_OUTPUT);
        mSpeakerProfile = (ListPreference) findPreference(PREF_SPEAKER_PROFILE);
        mHeadsetType = (ListPreference) findPreference(PREF_HEADSET);
        mPreset = (ListPreference) findPreference(PREF_PRESET);
        mHifiCategory = findPreference(PREF_HIFI_CATEGORY);
        mSurround = (SwitchPreference) findPreference(PREF_SURROUND);
        mHifi = (SwitchPreference) findPreference(PREF_HIFI);
        mScenes = (ListPreference) findPreference(PREF_SCENE);

        mOutputMode.setOnPreferenceChangeListener(this);
        mSpeakerProfile.setOnPreferenceChangeListener(this);
        mHeadsetType.setOnPreferenceChangeListener(this);
        mPreset.setOnPreferenceChangeListener(this);
        mSurround.setOnPreferenceChangeListener(this);
        mHifi.setOnPreferenceChangeListener(this);
        mScenes.setOnPreferenceChangeListener(this);

        if (!mSupported) {
            mSwitchBar.setEnabled(false);
        }
        syncUiState();

        // Only listen to the switch once the screen is fully set up.
        mSwitchBar.addOnSwitchChangeListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mDiracUtils != null) {
            mDiracUtils.addStateListener(this);
            syncUiState();
        }
    }

    @Override
    public void onPause() {
        if (mDiracUtils != null) {
            mDiracUtils.removeStateListener(this);
        }
        super.onPause();
    }

    @Override
    public void onStateChanged() {
        Activity activity = getActivity();
        if (activity != null) {
            activity.runOnUiThread(this::syncUiState);
        }
    }

    private void syncUiState() {
        boolean enhancerEnabled = mSupported && mDiracUtils != null && mDiracUtils.isDiracEnabled();
        if (mDiracUtils != null && getActivity() != null) {
            android.content.SharedPreferences p =
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(getActivity());
            mOutputMode.setValue(p.getString(PREF_OUTPUT, "0"));
            mSpeakerProfile.setValue(p.getString(PREF_SPEAKER_PROFILE, "0"));
            mHifi.setChecked(p.getBoolean(PREF_HIFI, false));
            mSurround.setChecked(p.getBoolean(PREF_SURROUND, false));
            mScenes.setValue(p.getString(PREF_SCENE, "4"));
            mPreset.setValue(p.getString(PREF_PRESET, "0,1,1.5,-1,-1.5,1,1.5,-0.5,1,2"));
            mHeadsetType.setValue(p.getString(PREF_HEADSET, "0"));
        }
        setSwitchSilently(enhancerEnabled);
    }

    private int currentOutput() {
        return parseInt(mOutputMode.getValue(), 0);
    }

    private void updateDependents(boolean enabled) {
        updateDependents(enabled, currentOutput());
    }

    private void updateDependents(boolean enabled, int output) {
        final boolean active = mSupported && enabled;
        final boolean speaker = output == OUTPUT_SPEAKER;
        final boolean hifi = mHifi.isChecked();

        mOutputMode.setEnabled(active);
        mSpeakerProfile.setVisible(speaker);
        mSpeakerProfile.setEnabled(active && speaker);

        // Headphone-only controls are hidden while the phone speaker is active.
        final boolean showHeadphone = !speaker;
        mHifiCategory.setVisible(showHeadphone);
        mScenes.setVisible(showHeadphone);
        mHeadsetType.setVisible(showHeadphone);
        mPreset.setVisible(showHeadphone);
        mSurround.setVisible(showHeadphone);

        mHifi.setEnabled(active && showHeadphone);
        mScenes.setEnabled(active && showHeadphone);
        mSurround.setEnabled(active && showHeadphone && !hifi);
        mHeadsetType.setEnabled(active && showHeadphone && !hifi);
        mPreset.setEnabled(active && showHeadphone && !hifi);
    }

    private void setSwitchSilently(boolean checked) {
        mIgnoreSwitch = true;
        mSwitchBar.setChecked(checked);
        mIgnoreSwitch = false;
        updateDependents(checked);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        final DiracUtils utils = mDiracUtils;
        if (utils == null || !mSupported) return false;
        switch (preference.getKey()) {
            case PREF_OUTPUT: {
                final int output = parseInt(newValue.toString(), 0);
                utils.runAsync(() -> utils.setOutputMode(output));
                updateDependents(utils.isDiracEnabled(), output);
                return true;
            }
            case PREF_SPEAKER_PROFILE: {
                final int profile = parseInt(newValue.toString(), 0);
                utils.runAsync(() -> utils.setSpeakerProfile(profile));
                return true;
            }
            case PREF_HEADSET: {
                final int type = parseInt(newValue.toString(), 0);
                utils.runAsync(() -> utils.setHeadsetType(type));
                return true;
            }
            case PREF_HIFI: {
                final boolean on = (Boolean) newValue;
                utils.runAsync(() -> utils.setHifiMode(on ? 1 : 0));
                if (utils.isDiracEnabled() && currentOutput() != OUTPUT_SPEAKER) {
                    mHeadsetType.setEnabled(!on);
                    mPreset.setEnabled(!on);
                    mSurround.setEnabled(!on);
                }
                return true;
            }
            case PREF_PRESET: {
                final String preset = (String) newValue;
                int idx = mPreset.findIndexOfValue(preset);
                final int scene = (idx >= 0 && idx < PRESET_SCENES.length)
                        ? PRESET_SCENES[idx] : -1;
                if (scene > 0) {
                    mScenes.setValue(String.valueOf(scene));
                }
                utils.runAsync(() -> {
                    utils.setLevel(preset);
                    if (scene > 0) {
                        utils.setScenario(scene);
                    }
                });
                return true;
            }
            case PREF_SCENE: {
                final int scene = parseInt(newValue.toString(), 4);
                utils.runAsync(() -> utils.setScenario(scene));
                return true;
            }
            case PREF_SURROUND: {
                final boolean on = (Boolean) newValue;
                utils.runAsync(() -> utils.setSurroundEnabled(on));
                return true;
            }
            default:
                return false;
        }
    }

    @Override
    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
        if (mIgnoreSwitch) return;

        final DiracUtils utils = mDiracUtils;
        if (utils == null || !mSupported) {
            setSwitchSilently(false);
            return;
        }

        updateDependents(isChecked);

        // Audio calls can take a while: keep them off the UI thread.
        utils.runAsync(() -> {
            boolean ok = utils.setEnabled(isChecked);
            if (!ok) {
                Log.w(TAG, "Could not switch Dirac " + (isChecked ? "on" : "off"));
                Activity activity = getActivity();
                if (activity != null) {
                    activity.runOnUiThread(this::syncUiState);
                }
            }
        });
    }
}
