/*
 * Copyright (C) 2021 crDroid Android Project
 * Copyright (C) 2021 Chaldeaprjkt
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

package org.lineageos.settings.refreshrate;

import android.content.Context;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.view.Display;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class RefreshTileService extends TileService {
    private static final String KEY_MIN_REFRESH_RATE = "min_refresh_rate";
    private static final String KEY_PEAK_REFRESH_RATE = "peak_refresh_rate";

    private Context context;
    private Tile tile;

    private final List<Integer> availableRates = new ArrayList<>();
    private int activeRateMin;
    private int activeRateMax;

    @Override
    public void onCreate() {
        super.onCreate();
        context = getApplicationContext();
        Display.Mode mode = context.getDisplay().getMode();
        Display.Mode[] modes = context.getDisplay().getSupportedModes();
        for (Display.Mode m : modes) {
            int rate = (int) Math.round(m.getRefreshRate());
            if (m.getPhysicalWidth() == mode.getPhysicalWidth() &&
                m.getPhysicalHeight() == mode.getPhysicalHeight() &&
                !availableRates.contains(rate)) {
                availableRates.add(rate);
            }
        }
        Collections.sort(availableRates);
        syncFromSettings();
    }

    private int getSettingOf(String key) {
        if (availableRates.isEmpty()) {
            return 0;
        }
        int highestIndex = availableRates.size() - 1;
        boolean isMin = KEY_MIN_REFRESH_RATE.equals(key);
        float defaultRate = isMin ? availableRates.get(0) : availableRates.get(highestIndex);
        float rate = Settings.System.getFloat(context.getContentResolver(), key, defaultRate);
        if (isMin && rate <= 0f) {
            return 0;
        }
        int active = availableRates.indexOf((int) Math.round(rate));
        return active >= 0 ? active : (isMin ? 0 : highestIndex);
    }

    private void syncFromSettings() {
        if (availableRates.isEmpty()) {
            return;
        }
        activeRateMin = getSettingOf(KEY_MIN_REFRESH_RATE);
        activeRateMax = getSettingOf(KEY_PEAK_REFRESH_RATE);
    }

    private void cycleRefreshRate() {
        if (availableRates.isEmpty()) {
            return;
        }
        int highestIndex = availableRates.size() - 1;
        if (activeRateMin == activeRateMax && activeRateMax == highestIndex && highestIndex > 0) {
            Settings.System.putFloat(context.getContentResolver(), KEY_MIN_REFRESH_RATE, availableRates.get(0));
            Settings.System.putFloat(context.getContentResolver(), KEY_PEAK_REFRESH_RATE, availableRates.get(highestIndex));
            return;
        }
        int next = (activeRateMin != activeRateMax) ? 0 : (activeRateMax + 1) % availableRates.size();
        float rate = availableRates.get(next);
        Settings.System.putFloat(context.getContentResolver(), KEY_MIN_REFRESH_RATE, rate);
        Settings.System.putFloat(context.getContentResolver(), KEY_PEAK_REFRESH_RATE, rate);
    }

    private void updateTileView() {
        if (availableRates.isEmpty()) {
            return;
        }
        String displayText;
        int minIndex = Math.min(activeRateMin, activeRateMax);
        int maxIndex = Math.max(activeRateMin, activeRateMax);
        int min = availableRates.get(minIndex);
        int max = availableRates.get(maxIndex);

        displayText = String.format(Locale.US, min == max ? "%d Hz" : "%d - %d Hz", min, max);
        tile.setContentDescription(displayText);
        tile.setSubtitle(displayText);
        tile.setState(min == max ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        tile = getQsTile();
        syncFromSettings();
        updateTileView();
    }

    @Override
    public void onClick() {
        super.onClick();
        cycleRefreshRate();
        syncFromSettings();
        updateTileView();
    }
}