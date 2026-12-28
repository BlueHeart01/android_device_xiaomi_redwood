package org.lineageos.settings.dirac;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class DiracTileService extends TileService implements DiracUtils.StateListener {

    private DiracUtils mDiracUtils;

    @Override
    public void onStartListening() {
        super.onStartListening();
        try {
            mDiracUtils = DiracUtils.getInstance(getApplicationContext());
            mDiracUtils.addStateListener(this);
        } catch (Exception e) {
            mDiracUtils = null;
        }
        refreshTile();
    }

    @Override
    public void onStopListening() {
        if (mDiracUtils != null) {
            mDiracUtils.removeStateListener(this);
        }
        super.onStopListening();
    }

    @Override
    public void onStateChanged() {
        refreshTile();
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        if (mDiracUtils == null || !mDiracUtils.isDiracSupported()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
        } else if (mDiracUtils.isDiracEnabled()) {
            tile.setState(Tile.STATE_ACTIVE);
        } else {
            tile.setState(Tile.STATE_INACTIVE);
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        final DiracUtils utils = mDiracUtils;
        Tile tile = getQsTile();
        if (utils == null || tile == null || !utils.isDiracSupported()) {
            return;
        }
        final boolean enable = tile.getState() != Tile.STATE_ACTIVE;
        tile.setState(enable ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
        // Audio calls off the main thread so the shade never freezes
        utils.runAsync(() -> utils.setEnabled(enable));
    }
}
