/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.standby;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragment;
import androidx.preference.SwitchPreferenceCompat;

import org.lineageos.settings.R;

public class LowPowerStandbyFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private static final String KEY_ENABLED = "low_power_standby_enabled";
    private static final String KEY_ACTIVE_DURING_MAINTENANCE =
            "low_power_standby_active_during_maintenance";

    private PowerManager mPowerManager;
    private SwitchPreferenceCompat mEnabledPref;
    private SwitchPreferenceCompat mMaintenancePref;
    private boolean mObserverRegistered;

    private final ContentObserver mSettingsObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    updatePreferences();
                }
            };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.low_power_standby_settings, rootKey);

        final Context context = getContext();
        mPowerManager = context != null ? context.getSystemService(PowerManager.class) : null;
        mEnabledPref = findPreference(KEY_ENABLED);
        mMaintenancePref = findPreference(KEY_ACTIVE_DURING_MAINTENANCE);

        final boolean supported = mPowerManager != null && mPowerManager.isLowPowerStandbySupported();
        if (mEnabledPref != null) {
            mEnabledPref.setEnabled(supported);
            if (supported) {
                mEnabledPref.setOnPreferenceChangeListener(this);
            } else {
                mEnabledPref.setSummary(R.string.low_power_standby_unavailable);
            }
        }
        if (mMaintenancePref != null) {
            mMaintenancePref.setEnabled(supported);
            if (supported) {
                mMaintenancePref.setOnPreferenceChangeListener(this);
            }
        }
        updatePreferences();
    }

    @Override
    public void onResume() {
        super.onResume();
        final Context context = getContext();
        if (context != null && !mObserverRegistered) {
            context.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.LOW_POWER_STANDBY_ENABLED),
                    false, mSettingsObserver);
            context.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(
                            Settings.Global.LOW_POWER_STANDBY_ACTIVE_DURING_MAINTENANCE),
                    false, mSettingsObserver);
            mObserverRegistered = true;
        }
        updatePreferences();
    }

    @Override
    public void onPause() {
        super.onPause();
        final Context context = getContext();
        if (context != null && mObserverRegistered) {
            context.getContentResolver().unregisterContentObserver(mSettingsObserver);
            mObserverRegistered = false;
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (mPowerManager == null || !mPowerManager.isLowPowerStandbySupported()) {
            return false;
        }

        final boolean checked = (Boolean) newValue;
        final String key = preference.getKey();
        if (KEY_ENABLED.equals(key)) {
            mPowerManager.setLowPowerStandbyEnabled(checked);
            final Context context = getContext();
            if (context != null) {
                LowPowerStandbyTileService.updateTile(context);
            }
            return true;
        }
        if (KEY_ACTIVE_DURING_MAINTENANCE.equals(key)) {
            mPowerManager.setLowPowerStandbyActiveDuringMaintenance(checked);
            return true;
        }
        return false;
    }

    private void updatePreferences() {
        if (mPowerManager == null || !mPowerManager.isLowPowerStandbySupported()) {
            if (mEnabledPref != null) {
                mEnabledPref.setChecked(false);
            }
            if (mMaintenancePref != null) {
                mMaintenancePref.setChecked(false);
            }
            return;
        }

        final boolean enabled = mPowerManager.isLowPowerStandbyEnabled();
        if (mEnabledPref != null) {
            mEnabledPref.setChecked(enabled);
        }

        final Context context = getContext();
        if (context != null && mMaintenancePref != null) {
            final boolean activeDuringMaintenance = Settings.Global.getInt(
                    context.getContentResolver(),
                    Settings.Global.LOW_POWER_STANDBY_ACTIVE_DURING_MAINTENANCE, 0) != 0;
            mMaintenancePref.setChecked(activeDuringMaintenance);
        }
    }
}
