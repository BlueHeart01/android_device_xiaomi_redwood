/*
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.dirac;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.lineageos.settings.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the legacy Mi Sound tile identity, displaying only confirmed DSP state. */
public final class DiracTileService extends TileService {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private int generation;
    private boolean listening;
    private boolean pending;

    @Override
    public void onStartListening() {
        super.onStartListening();
        listening = true;
        request(false);
    }

    @Override
    public void onStopListening() {
        listening = false;
        generation++;
        pending = false;
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!pending && listening) request(true);
    }

    private void request(boolean toggle) {
        final int token = ++generation;
        pending = true;
        WORKER.execute(() -> {
            MiSoundController.Status status = MiSoundController.Status.UNAVAILABLE;
            try {
                MiSoundController c = MiSoundController.get(getApplicationContext());
                synchronized (c) {
                    status = c.status();
                    if (toggle && status == MiSoundController.Status.ACTIVE) c.setEnabled(false);
                    else if (toggle && status == MiSoundController.Status.AVAILABLE) c.setEnabled(true);
                    status = c.status();
                }
            } catch (RuntimeException e) {
                status = MiSoundController.Status.ERROR;
            }
            final MiSoundController.Status result = status;
            getMainExecutor().execute(() -> {
                if (!listening || token != generation) return;
                pending = false;
                Tile tile = getQsTile();
                if (tile == null) return;
                switch (result) {
                    case ACTIVE:
                        tile.setState(Tile.STATE_ACTIVE);
                        tile.setSubtitle(getString(R.string.misound_status_active));
                        break;
                    case AVAILABLE:
                        tile.setState(Tile.STATE_INACTIVE);
                        tile.setSubtitle(getString(R.string.misound_status_bypass));
                        break;
                    case PAUSED:
                        tile.setState(Tile.STATE_UNAVAILABLE);
                        tile.setSubtitle(getString(R.string.misound_paused));
                        break;
                    default:
                        tile.setState(Tile.STATE_UNAVAILABLE);
                        tile.setSubtitle(null);
                        break;
                }
                tile.updateTile();
            });
        });
    }
}
