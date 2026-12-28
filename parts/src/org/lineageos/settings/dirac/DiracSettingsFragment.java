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
import android.widget.CompoundButton;
import android.util.Log;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceFragment;
import androidx.preference.SwitchPreference;

import com.android.settingslib.widget.MainSwitchPreference;

import org.lineageos.settings.R;

public class DiracSettingsFragment extends PreferenceFragment implements
        OnPreferenceChangeListener, CompoundButton.OnCheckedChangeListener {

    private static final String TAG = "DiracSettingsFragment";
    private static final String PREF_ENABLE = "dirac_enable";
    private static final String PREF_HEADSET = "dirac_headset_pref";
    private static final String PREF_HIFI = "dirac_hifi_pref";
    private static final String PREF_PRESET = "dirac_preset_pref";
    private static final String PREF_SCENE = "scenario_selection";
    private static final String PREF_LOUDNESS = "dirac_loudness_pref";
    // Scene linked to each preset: Xiaomi 15 Ultra, Music, Movie, Vocal, Speaker, Balanced
    private static final int[] PRESET_SCENES = {4, 1, 2, 3, 4, 4};

    private MainSwitchPreference mSwitchBar;

    private ListPreference mHeadsetType;
    private ListPreference mPreset;
    private SwitchPreference mHifi;
    private SwitchPreference mLoudness;
    private ListPreference mScenes;
    private DiracUtils mDiracUtils;

    // True while we change the main switch from code, so it is not
    // treated as a user toggle.
    private boolean mIgnoreSwitch;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        try {
            mDiracUtils = DiracUtils.getInstance(getActivity());
            mDiracUtils.migrateLegacyPrefsIfNeeded();
        } catch (Exception e) {
            Log.d(TAG, "Dirac is not present in system");
        }

        addPreferencesFromResource(R.xml.dirac_settings);

        // Find every preference first, so nothing is null when a
        // listener fires.
        mSwitchBar = (MainSwitchPreference) findPreference(PREF_ENABLE);
        mHeadsetType = (ListPreference) findPreference(PREF_HEADSET);
        mPreset = (ListPreference) findPreference(PREF_PRESET);
        mHifi = (SwitchPreference) findPreference(PREF_HIFI);
        mLoudness = (SwitchPreference) findPreference(PREF_LOUDNESS);
        mScenes = (ListPreference) findPreference(PREF_SCENE);

        mHeadsetType.setOnPreferenceChangeListener(this);
        mPreset.setOnPreferenceChangeListener(this);
        mHifi.setOnPreferenceChangeListener(this);
        mLoudness.setOnPreferenceChangeListener(this);
        mScenes.setOnPreferenceChangeListener(this);

        // Saved state is the truth; reading it back from the effect made
        // the switch flip back and could crash here.
        boolean enhancerEnabled = mDiracUtils != null && mDiracUtils.isDiracEnabled();
        setSwitchSilently(enhancerEnabled);

        // Only listen to the switch once the screen is fully set up.
        mSwitchBar.addOnSwitchChangeListener(this);
    }

    private void updateDependents(boolean enabled) {
        boolean hifi = mHifi.isChecked();
        mHifi.setEnabled(enabled);
        mScenes.setEnabled(enabled);
        mHeadsetType.setEnabled(enabled && !hifi);
        mPreset.setEnabled(enabled && !hifi);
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
        if (utils == null) return false;
        switch (preference.getKey()) {
            case PREF_HEADSET: {
                final int type = Integer.parseInt(newValue.toString());
                utils.runAsync(() -> utils.setHeadsetType(type));
                return true;
            }
            case PREF_HIFI: {
                final boolean on = (Boolean) newValue;
                utils.runAsync(() -> utils.setHifiMode(on ? 1 : 0));
                if (utils.isDiracEnabled()) {
                    mHeadsetType.setEnabled(!on);
                    mPreset.setEnabled(!on);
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
                final int scene = Integer.parseInt(newValue.toString());
                utils.runAsync(() -> utils.setScenario(scene));
                return true;
            }
            case PREF_LOUDNESS: {
                final boolean on = (Boolean) newValue;
                utils.runAsync(() -> utils.setLoudness(on));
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
        if (utils == null) {
            setSwitchSilently(false);
            return;
        }

        if (!isChecked) {
            mHifi.setChecked(false);
        }
        updateDependents(isChecked);

        // Audio calls can take a while: keep them off the UI thread.
        utils.runAsync(() -> {
            boolean ok = utils.setEnabled(isChecked);
            if (ok && !isChecked) {
                utils.setHifiMode(0);
            }
            if (!ok) {
                Log.w(TAG, "Could not switch Dirac " + (isChecked ? "on" : "off"));
                Activity activity = getActivity();
                if (activity != null) {
                    activity.runOnUiThread(() -> setSwitchSilently(!isChecked));
                }
            }
        });
    }
}
