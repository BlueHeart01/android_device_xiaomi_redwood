package org.lineageos.settings.dirac;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class DiracTileService extends TileService {

    private DiracUtils mDiracUtils;

    @Override
    public void onStartListening() {
        try {
            mDiracUtils = DiracUtils.getInstance(getApplicationContext());
        } catch (Exception e) {
            mDiracUtils = null;
        }

        Tile tile = getQsTile();
        if (tile != null) {
            if (mDiracUtils == null) {
                tile.setState(Tile.STATE_UNAVAILABLE);
            } else if (mDiracUtils.isDiracEnabled()) {
                tile.setState(Tile.STATE_ACTIVE);
            } else {
                tile.setState(Tile.STATE_INACTIVE);
            }
            tile.updateTile();
        }
        super.onStartListening();
    }

    @Override
    public void onClick() {
        final DiracUtils utils = mDiracUtils;
        Tile tile = getQsTile();
        if (utils != null && tile != null) {
            final boolean enable = tile.getState() != Tile.STATE_ACTIVE;
            tile.setState(enable ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.updateTile();
            // Audio calls off the main thread so the shade never freezes
            utils.runAsync(() -> utils.setEnabled(enable));
        }
        super.onClick();
    }
}
