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

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.audiofx.LoudnessEnhancer;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.KeyEvent;

import androidx.preference.PreferenceManager;

import java.util.List;

public class DiracUtils {

    private static final String TAG = "DiracUtils";
    private static final String PREF_ENABLE = "dirac_enable";
    private static final String PREF_HEADSET = "dirac_headset_pref";
    private static final String PREF_HIFI = "dirac_hifi_pref";
    private static final String PREF_PRESET = "dirac_preset_pref";
    private static final String PREF_SCENE = "scenario_selection";
    private static final String PREF_LOUDNESS = "dirac_loudness_pref";
    private static final String DEFAULT_PRESET = "0,2,-1,0,2,1,1";
    // 3.5 dB expressed in millibels
    private static final int LOUDNESS_GAIN_MB = 350;

    private static DiracUtils mInstance;

    private final Context mContext;
    private final MediaSessionManager mMediaSessionManager;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    // All audio binder calls run here so the settings UI never blocks.
    private final HandlerThread mWorkerThread;
    private final Handler mWorker;

    private DiracSound mDiracSound;
    private LoudnessEnhancer mLoudness;

    private interface EffectOp {
        void run(DiracSound fx) throws Exception;
    }

    public DiracUtils(Context context) {
        Context app = context.getApplicationContext();
        mContext = app != null ? app : context;
        mMediaSessionManager = (MediaSessionManager)
                mContext.getSystemService(Context.MEDIA_SESSION_SERVICE);
        // Throws if the effect is not present; callers handle that.
        mDiracSound = new DiracSound(0, 0);
        mWorkerThread = new HandlerThread("DiracWorker");
        mWorkerThread.start();
        mWorker = new Handler(mWorkerThread.getLooper());
    }

    public static synchronized DiracUtils getInstance(Context context) {
        if (mInstance == null) {
            mInstance = new DiracUtils(context);
        }

        return mInstance;
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(mContext);
    }

    /** Runs a task on the worker thread; exceptions are logged, never fatal. */
    public void runAsync(final Runnable task) {
        mWorker.post(() -> {
            try {
                task.run();
            } catch (Exception e) {
                Log.w(TAG, "Dirac task failed", e);
            }
        });
    }

    // Returns a usable effect, recreating it if control was lost
    // (another client took it, or audioserver restarted).
    private synchronized DiracSound effect() {
        if (mDiracSound != null) {
            boolean ok;
            try {
                ok = mDiracSound.hasControl();
            } catch (Exception e) {
                ok = false;
            }
            if (!ok) {
                releaseEffect();
            }
        }
        if (mDiracSound == null) {
            mDiracSound = new DiracSound(0, 0);
        }
        return mDiracSound;
    }

    private synchronized void releaseEffect() {
        if (mDiracSound != null) {
            try {
                mDiracSound.release();
            } catch (Exception ignored) {
            }
            mDiracSound = null;
        }
    }

    private synchronized void guarded(EffectOp op) {
        try {
            op.run(effect());
        } catch (Exception e) {
            Log.w(TAG, "Dirac effect call failed, will recreate effect", e);
            releaseEffect();
        }
    }

    private void triggerPlayPause(MediaController controller) {
        long when = SystemClock.uptimeMillis();
        final KeyEvent evDownPause = new KeyEvent(when, when, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0);
        final KeyEvent evUpPause = KeyEvent.changeAction(evDownPause, KeyEvent.ACTION_UP);
        final KeyEvent evDownPlay = new KeyEvent(when, when, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0);
        final KeyEvent evUpPlay = KeyEvent.changeAction(evDownPlay, KeyEvent.ACTION_UP);
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                controller.dispatchMediaButtonEvent(evDownPause);
            }
        });
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                controller.dispatchMediaButtonEvent(evUpPause);
            }
        }, 20);
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                controller.dispatchMediaButtonEvent(evDownPlay);
            }
        }, 1000);
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                controller.dispatchMediaButtonEvent(evUpPlay);
            }
        }, 1020);
    }

    private int getMediaControllerPlaybackState(MediaController controller) {
        if (controller != null) {
            final PlaybackState playbackState = controller.getPlaybackState();
            if (playbackState != null) {
                return playbackState.getState();
            }
        }
        return PlaybackState.STATE_NONE;
    }

    private void refreshPlaybackIfNecessary() {
        if (mMediaSessionManager == null) return;

        try {
            final List<MediaController> sessions
                    = mMediaSessionManager.getActiveSessionsForUser(
                    null, UserHandle.ALL);
            for (MediaController aController : sessions) {
                if (PlaybackState.STATE_PLAYING ==
                        getMediaControllerPlaybackState(aController)) {
                    triggerPlayPause(aController);
                    break;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not refresh playback", e);
        }
    }

    private void applyLevels(DiracSound fx, String preset) {
        String[] level = preset.split("\\s*,\\s*");
        for (int band = 0; band < level.length; band++) {
            fx.setLevel(band, Float.valueOf(level[band]));
        }
    }

    private void applyHifi(DiracSound fx, int mode) {
        AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        audioManager.setParameters("hifi_mode=" + (mode == 1));
        fx.setHifiMode(mode);
    }

    // Push every saved setting into the effect (it starts at defaults).
    private void applySavedSettings(DiracSound fx) {
        SharedPreferences p = prefs();
        fx.setHeadsetType(Integer.parseInt(p.getString(PREF_HEADSET, "0")));
        applyLevels(fx, p.getString(PREF_PRESET, DEFAULT_PRESET));
        fx.setScenario(Integer.parseInt(p.getString(PREF_SCENE, "4")));
        if (p.getBoolean(PREF_HIFI, false)) {
            applyHifi(fx, 1);
        }
    }

    /** Re-applies saved loudness and Dirac state after boot (async). */
    public void restoreSettings() {
        runAsync(() -> {
            setLoudness(prefs().getBoolean(PREF_LOUDNESS, true));
            if (prefs().getBoolean(PREF_ENABLE, false)) {
                applyState(true);
            }
        });
    }

    private synchronized boolean applyState(boolean enable) {
        try {
            DiracSound fx = effect();
            fx.setEnabled(enable);
            fx.setMusic(enable ? 1 : 0);
            if (enable) {
                applySavedSettings(fx);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to apply Dirac state", e);
            releaseEffect();
            return false;
        }
    }

    /** Call from a worker thread (see runAsync). Returns false on failure. */
    public boolean setEnabled(boolean enable) {
        boolean ok = applyState(enable);
        if (ok) {
            prefs().edit().putBoolean(PREF_ENABLE, enable).apply();
            if (enable) {
                refreshPlaybackIfNecessary();
            }
        }
        return ok;
    }

    // The saved switch is the source of truth, not an effect read-back.
    public boolean isDiracEnabled() {
        return prefs().getBoolean(PREF_ENABLE, false);
    }

    public void setLevel(String preset) {
        guarded(fx -> applyLevels(fx, preset));
    }

    public void setHeadsetType(int paramInt) {
        guarded(fx -> fx.setHeadsetType(paramInt));
    }

    public boolean getHifiMode() {
        return prefs().getBoolean(PREF_HIFI, false);
    }

    public void setHifiMode(int paramInt) {
        guarded(fx -> applyHifi(fx, paramInt));
    }

    public void setScenario(int sceneInt) {
        guarded(fx -> fx.setScenario(sceneInt));
    }

    // Global +3.5 dB loudness (AOSP LoudnessEnhancer has a built-in limiter)
    public synchronized void setLoudness(boolean enable) {
        try {
            if (mLoudness == null) {
                mLoudness = new LoudnessEnhancer(0);
            }
            mLoudness.setTargetGain(enable ? LOUDNESS_GAIN_MB : 0);
            mLoudness.setEnabled(enable);
        } catch (Exception e) {
            Log.w(TAG, "Loudness enhancer unavailable", e);
            try {
                if (mLoudness != null) mLoudness.release();
            } catch (Exception ignored) {
            }
            mLoudness = null;
        }
    }
}
