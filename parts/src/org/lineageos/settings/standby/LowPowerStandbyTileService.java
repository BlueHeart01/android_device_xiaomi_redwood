/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.standby;

import android.content.ComponentName;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import org.lineageos.settings.R;

public class LowPowerStandbyTileService extends TileService {

    private static final String TAG = "LowPowerStandbyTile";

    private PowerManager mPowerManager;
    private boolean mObserverRegistered;

    private final ContentObserver mSettingsObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    updateTileUI();
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        mPowerManager = getSystemService(PowerManager.class);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        if (!mObserverRegistered) {
            getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.LOW_POWER_STANDBY_ENABLED),
                    false, mSettingsObserver);
            mObserverRegistered = true;
        }
        updateTileUI();
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        if (mObserverRegistered) {
            getContentResolver().unregisterContentObserver(mSettingsObserver);
            mObserverRegistered = false;
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        if (mPowerManager == null || !mPowerManager.isLowPowerStandbySupported()) {
            updateTileUI();
            return;
        }

        final boolean nextEnabled = !mPowerManager.isLowPowerStandbyEnabled();
        mPowerManager.setLowPowerStandbyEnabled(nextEnabled);
        updateTileUI();
    }

    private void updateTileUI() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }

        if (mPowerManager == null || !mPowerManager.isLowPowerStandbySupported()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle(getString(R.string.low_power_standby_tile_unavailable));
            tile.updateTile();
            return;
        }

        final boolean enabled = mPowerManager.isLowPowerStandbyEnabled();
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setSubtitle(getString(enabled
                ? R.string.low_power_standby_on
                : R.string.low_power_standby_off));
        tile.updateTile();
    }

    public static void updateTile(Context context) {
        try {
            requestListeningState(context,
                    new ComponentName(context, LowPowerStandbyTileService.class));
        } catch (Exception e) {
            Log.e(TAG, "Failed to refresh tile state", e);
        }
    }
}
