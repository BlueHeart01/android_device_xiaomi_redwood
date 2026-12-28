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
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemProperties;
import android.util.Log;

import androidx.preference.PreferenceManager;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

public class DiracUtils {

    public interface StateListener {
        void onStateChanged();
    }

    private static final String TAG = "DiracUtils";
    private static final String PREF_ENABLE = "dirac_enable";
    private static final String PREF_HEADSET = "dirac_headset_pref";
    private static final String PREF_HIFI = "dirac_hifi_pref";
    private static final String PREF_PRESET = "dirac_preset_pref";
    private static final String PREF_SCENE = "scenario_selection";
    private static final String PREF_SURROUND = "dirac_surround_pref";
    private static final String PREF_LOUDNESS = "dirac_loudness_pref";
    private static final String PREF_TUNING_VERSION = "dirac_tuning_version";
    private static final int TUNING_VERSION = 3;
    private static final String DEFAULT_PRESET = "0,1,1.5,-1,-1.5,1,1.5,-0.5,1,2";
    // Automatic speaker loudness boost while Mi Dirac is active (protected by soft limiter + amp ACF)
    private static final int SPEAKER_GAIN_MB = 220;
    // Extra manual loudness boost (1.5 dB); combined speaker ceiling capped at 3.2 dB
    private static final int LOUDNESS_GAIN_MB = 150;
    private static final int SPEAKER_EXTRA_LOUDNESS_MB = 100;

    private static final UUID EFFECT_TYPE_DOLBY =
            UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa");
    private static final int DOLBY_PARAM_CPDP_VALUES = 5;
    private static final int DOLBY_PARAM_ENABLE = 0;
    private static final int DOLBY_PROBE_PRIORITY = -1;
    private static final int DOLBY_OVERRIDE_PRIORITY = 1000;

    private static DiracUtils mInstance;

    private final Context mContext;
    private final AudioManager mAudioManager;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    // All audio binder calls run here so the settings UI never blocks.
    private final HandlerThread mWorkerThread;
    private final Handler mWorker;
    private final Set<StateListener> mListeners = new CopyOnWriteArraySet<>();

    private DiracSound mDiracSound;
    private AudioEffect mDolbyWatcher;
    private LoudnessEnhancer mLoudness;
    private boolean mServerDown;
    private boolean mCallbacksRegistered;

    private interface EffectOp {
        void run(DiracSound fx) throws Exception;
    }

    private final AudioDeviceCallback mDeviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            mWorker.post(() -> {
                synchronized (DiracUtils.this) {
                    updateLoudnessLocked(isDiracEnabled());
                }
            });
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            mWorker.post(() -> {
                synchronized (DiracUtils.this) {
                    updateLoudnessLocked(isDiracEnabled());
                }
            });
        }
    };

    private final AudioManager.AudioServerStateCallback mServerCallback =
            new AudioManager.AudioServerStateCallback() {
                @Override
                public void onAudioServerDown() {
                    synchronized (DiracUtils.this) {
                        mServerDown = true;
                        releaseEffect();
                        releaseDolbyWatcher();
                        releaseLoudness();
                    }
                }

                @Override
                public void onAudioServerUp() {
                    synchronized (DiracUtils.this) {
                        mServerDown = false;
                    }
                    watchDolby();
                    if (isDiracEnabled() && !isDolbyEnabled()) {
                        applyState(true);
                    } else {
                        synchronized (DiracUtils.this) {
                            updateLoudnessLocked(isDiracEnabled());
                        }
                    }
                }
            };

    private DiracUtils(Context context) {
        Context app = context.getApplicationContext();
        mContext = app != null ? app : context;
        mAudioManager = mContext.getSystemService(AudioManager.class);
        mWorkerThread = new HandlerThread("DiracWorker");
        mWorkerThread.start();
        mWorker = new Handler(mWorkerThread.getLooper());
        mWorker.post(this::initCallbacks);
    }

    public static synchronized DiracUtils getInstance(Context context) {
        if (mInstance == null) {
            mInstance = new DiracUtils(context);
        }
        return mInstance;
    }

    public void addStateListener(StateListener listener) {
        if (listener != null) {
            mListeners.add(listener);
        }
    }

    public void removeStateListener(StateListener listener) {
        if (listener != null) {
            mListeners.remove(listener);
        }
    }

    private void notifyStateChanged() {
        mMainHandler.post(() -> {
            for (StateListener listener : mListeners) {
                listener.onStateChanged();
            }
        });
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(mContext);
    }

    /** Checks whether libmisoundfx is registered without instantiating it. */
    public boolean isDiracSupported() {
        try {
            AudioEffect.Descriptor[] descriptors = AudioEffect.queryEffects();
            if (descriptors == null) {
                return false;
            }
            for (AudioEffect.Descriptor d : descriptors) {
                if (DiracSound.EFFECT_TYPE_DIRACSOUND.equals(d.uuid)) {
                    return true;
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot query audio effects", e);
        }
        return false;
    }

    /** Reads Dolby DAP's active state via libswdap/IDms without taking control from daxService. */
    public boolean isDolbyEnabled() {
        AudioEffect probe = null;
        try {
            probe = new AudioEffect(AudioEffect.EFFECT_TYPE_NULL, EFFECT_TYPE_DOLBY,
                    DOLBY_PROBE_PRIORITY, 0);
            byte[] value = new byte[12];
            int status = probe.getParameter(DOLBY_PARAM_CPDP_VALUES + DOLBY_PARAM_ENABLE, value);
            if (status >= 4) {
                return ByteBuffer.wrap(value).order(ByteOrder.LITTLE_ENDIAN).getInt() > 0;
            }
        } catch (RuntimeException e) {
            Log.d(TAG, "Dolby parameter probe unavailable", e);
        } finally {
            if (probe != null) {
                try {
                    probe.release();
                } catch (RuntimeException ignored) {
                }
            }
        }
        return SystemProperties.getBoolean("persist.audio.dolby.enabled", false);
    }

    private void disableDolbyIfActive() {
        if (!isDolbyEnabled()) {
            return;
        }
        AudioEffect dap = null;
        try {
            dap = new AudioEffect(AudioEffect.EFFECT_TYPE_NULL, EFFECT_TYPE_DOLBY,
                    DOLBY_OVERRIDE_PRIORITY, 0);
            // Mirror DolbyAudioEffect.setDsOn(false): update IDms DS_ON first so daxService syncs
            // its UI/tile and persist.audio.dolby.enabled, then disable the AudioFlinger effect.
            byte[] payload = new byte[12];
            ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(DOLBY_PARAM_ENABLE)
                    .putInt(1)
                    .putInt(0);
            dap.setParameter(DOLBY_PARAM_CPDP_VALUES, payload);
            dap.setEnabled(false);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to yield Dolby effect", e);
        } finally {
            if (dap != null) {
                try {
                    dap.release();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private synchronized void initCallbacks() {
        if (mCallbacksRegistered || mAudioManager == null) {
            return;
        }
        try {
            mAudioManager.setAudioServerStateCallback(mWorker::post, mServerCallback);
            mAudioManager.registerAudioDeviceCallback(mDeviceCallback, mWorker);
            mCallbacksRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot register audio callbacks", e);
        }
        watchDolby();
    }

    private synchronized void watchDolby() {
        if (mDolbyWatcher != null || mServerDown) {
            return;
        }
        try {
            mDolbyWatcher = new AudioEffect(AudioEffect.EFFECT_TYPE_NULL, EFFECT_TYPE_DOLBY,
                    DOLBY_PROBE_PRIORITY, 0);
            mDolbyWatcher.setEnableStatusListener((effect, enabled) ->
                    mWorker.post(() -> onDolbyStateChanged(enabled)));
        } catch (RuntimeException e) {
            Log.d(TAG, "Dolby watcher unavailable", e);
            releaseDolbyWatcher();
        }
    }

    private synchronized void releaseDolbyWatcher() {
        if (mDolbyWatcher != null) {
            try {
                mDolbyWatcher.release();
            } catch (Exception ignored) {
            }
            mDolbyWatcher = null;
        }
    }

    private synchronized void onDolbyStateChanged(boolean dolbyEnabled) {
        if (dolbyEnabled && isDiracEnabled()) {
            Log.i(TAG, "Dolby enabled; yielding Mi Dirac cleanly");
            prefs().edit().putBoolean(PREF_ENABLE, false).apply();
            applyDisableLocked();
            updateLoudnessLocked(false);
            notifyStateChanged();
        } else {
            updateLoudnessLocked(isDiracEnabled());
        }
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
    // (another client took it, or audioserver restarted). Only call when Dirac is active.
    private synchronized DiracSound effect() {
        if (mServerDown) {
            throw new IllegalStateException("Audioserver is down");
        }
        if (mDiracSound != null && !mDiracSound.hasControl()) {
            releaseEffect();
        }
        if (mDiracSound == null) {
            DiracSound created = new DiracSound(0, 0);
            created.setControlStatusListener((e, granted) -> mWorker.post(() -> {
                synchronized (DiracUtils.this) {
                    if (mDiracSound != created || mServerDown || !granted) {
                        return;
                    }
                    if (isDiracEnabled() && !isDolbyEnabled()) {
                        releaseEffect();
                        applyState(true);
                    }
                }
            }));
            mDiracSound = created;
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
        if (!isDiracEnabled() || isDolbyEnabled()) {
            return;
        }
        try {
            op.run(effect());
        } catch (Exception e) {
            Log.w(TAG, "Dirac effect call failed, releasing effect", e);
            releaseEffect();
        }
    }

    public synchronized void migrateLegacyPrefsIfNeeded() {
        SharedPreferences p = prefs();
        if (p.getInt(PREF_TUNING_VERSION, 1) >= TUNING_VERSION) {
            return;
        }
        SharedPreferences.Editor editor = p.edit();
        String savedPreset = p.getString(PREF_PRESET, null);
        // Migrate legacy 7-band or v2 Xiaomi 15 Ultra preset to fuller speaker-tuned v3 default.
        if (savedPreset == null
                || savedPreset.split("\\s*,\\s*").length != DiracSound.EQ_BANDS
                || "0,0.5,0.5,-1.5,-2,0.5,1,-1,0.5,1.5".equals(savedPreset)) {
            editor.putString(PREF_PRESET, DEFAULT_PRESET);
        }
        editor.putBoolean(PREF_LOUDNESS, false);
        editor.putInt(PREF_TUNING_VERSION, TUNING_VERSION);
        editor.apply();
    }

    private void applyLevels(DiracSound fx, String preset) {
        String[] level = (preset == null || preset.trim().isEmpty())
                ? new String[0]
                : preset.split("\\s*,\\s*");
        for (int band = 0; band < DiracSound.EQ_BANDS; band++) {
            float gain = 0f;
            if (band < level.length && !level[band].isEmpty()) {
                try {
                    gain = Float.parseFloat(level[band]);
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Invalid EQ gain at band " + band + ": " + level[band], e);
                }
            }
            fx.setLevel(band, gain);
        }
    }

    private void applyHifi(DiracSound fx, int mode) {
        if (mAudioManager != null) {
            mAudioManager.setParameters("hifi_mode=" + (mode == 1));
        }
        fx.setHifiMode(mode);
        if (mode == 0) {
            applySavedSettings(fx);
        }
    }

    private void applyScenarioParams(DiracSound fx, int scene, boolean userSurround) {
        fx.setScenario(scene);
        try {
            boolean isMovie = (scene == 2);
            boolean isVocal = (scene == 3);
            fx.setMode(isMovie ? 1 : 0);
            fx.setMovie(isMovie ? 1 : 0);
            fx.setMovieMode(0);
            fx.setSurroundLevel(isMovie ? 1 : 0);
            fx.setVocalLevel(isVocal ? 1 : 0);
            fx.set3dSurround(userSurround);
        } catch (Exception e) {
            Log.d(TAG, "Extended MiSound scenario params unsupported", e);
        }
    }

    // Push every saved setting into the effect (it starts at defaults).
    private void applySavedSettings(DiracSound fx) {
        SharedPreferences p = prefs();
        int scene = Integer.parseInt(p.getString(PREF_SCENE, "4"));
        boolean surround = p.getBoolean(PREF_SURROUND, false);
        boolean hifi = p.getBoolean(PREF_HIFI, false);
        fx.setHeadsetType(Integer.parseInt(p.getString(PREF_HEADSET, "0")));
        applyLevels(fx, p.getString(PREF_PRESET, DEFAULT_PRESET));
        applyScenarioParams(fx, scene, surround);
        if (mAudioManager != null) {
            mAudioManager.setParameters("hifi_mode=" + hifi);
        }
        if (hifi) {
            fx.setHifiMode(1);
        }
    }

    /** Re-applies saved Dirac / speaker state after boot (async). */
    public void restoreSettings() {
        runAsync(() -> {
            initCallbacks();
            migrateLegacyPrefsIfNeeded();
            if (isDiracEnabled() && isDiracSupported()) {
                if (isDolbyEnabled()) {
                    prefs().edit().putBoolean(PREF_ENABLE, false).apply();
                    synchronized (DiracUtils.this) {
                        releaseEffect();
                        updateLoudnessLocked(false);
                    }
                } else {
                    applyState(true);
                }
            } else {
                synchronized (DiracUtils.this) {
                    // Never hold libmisoundfx open while Dirac is off or Dolby is active.
                    releaseEffect();
                    updateLoudnessLocked(false);
                }
            }
            notifyStateChanged();
        });
    }

    private synchronized void applyDisableLocked() {
        if (mAudioManager != null && prefs().getBoolean(PREF_HIFI, false)) {
            mAudioManager.setParameters("hifi_mode=false");
        }
        if (mDiracSound != null) {
            try {
                if (mDiracSound.hasControl()) {
                    mDiracSound.setMusic(0);
                    try {
                        mDiracSound.setMovie(0);
                    } catch (Exception ignored) {
                    }
                    mDiracSound.setEnabled(false);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to cleanly disable Dirac", e);
            }
            releaseEffect();
        }
    }

    private synchronized boolean applyState(boolean enable) {
        migrateLegacyPrefsIfNeeded();
        if (!enable) {
            applyDisableLocked();
            updateLoudnessLocked(false);
            return true;
        }
        if (!isDiracSupported()) {
            updateLoudnessLocked(false);
            return false;
        }
        try {
            disableDolbyIfActive();
            DiracSound fx = effect();
            fx.setEnabled(true);
            fx.setMusic(1);
            applySavedSettings(fx);
            updateLoudnessLocked(true);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Failed to apply Dirac state", e);
            releaseEffect();
            updateLoudnessLocked(false);
            return false;
        }
    }

    /** Call from a worker thread (see runAsync). Returns false on failure. */
    public boolean setEnabled(boolean enable) {
        boolean ok = applyState(enable);
        if (ok) {
            prefs().edit().putBoolean(PREF_ENABLE, enable).apply();
        }
        notifyStateChanged();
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
        guarded(fx -> applyScenarioParams(
                fx, sceneInt, prefs().getBoolean(PREF_SURROUND, false)));
    }

    public void setSurroundEnabled(boolean enabled) {
        guarded(fx -> fx.set3dSurround(enabled));
    }

    public synchronized void setLoudness(boolean enable) {
        prefs().edit().putBoolean(PREF_LOUDNESS, enable).apply();
        updateLoudnessLocked(isDiracEnabled());
    }

    private boolean isSpeakerRouteActive() {
        if (mAudioManager == null) {
            return false;
        }
        AudioDeviceInfo[] devices = mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (AudioDeviceInfo dev : devices) {
            switch (dev.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_LINE_ANALOG:
                case AudioDeviceInfo.TYPE_LINE_DIGITAL:
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_HDMI:
                case AudioDeviceInfo.TYPE_HDMI_ARC:
                case AudioDeviceInfo.TYPE_HDMI_EARC:
                case AudioDeviceInfo.TYPE_USB_DEVICE:
                case AudioDeviceInfo.TYPE_USB_ACCESSORY:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_AUX_LINE:
                case AudioDeviceInfo.TYPE_HEARING_AID:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                case AudioDeviceInfo.TYPE_BLE_BROADCAST:
                    return false;
                default:
                    break;
            }
        }
        return true;
    }

    private synchronized void releaseLoudness() {
        if (mLoudness != null) {
            try {
                mLoudness.release();
            } catch (Exception ignored) {
            }
            mLoudness = null;
        }
    }

    private synchronized void updateLoudnessLocked(boolean diracActive) {
        if (mServerDown) {
            releaseLoudness();
            return;
        }
        boolean dolbyOn = isDolbyEnabled();
        boolean manualLoudness = prefs().getBoolean(PREF_LOUDNESS, false);

        int targetGainMb = 0;
        if (!dolbyOn) {
            if (diracActive && isSpeakerRouteActive()) {
                targetGainMb = SPEAKER_GAIN_MB + (manualLoudness ? SPEAKER_EXTRA_LOUDNESS_MB : 0);
            } else if (manualLoudness) {
                targetGainMb = LOUDNESS_GAIN_MB;
            }
        }

        if (targetGainMb <= 0) {
            if (mLoudness != null) {
                try {
                    mLoudness.setTargetGain(0);
                    mLoudness.setEnabled(false);
                } catch (Exception ignored) {
                }
                releaseLoudness();
            }
            return;
        }

        try {
            if (mLoudness == null) {
                mLoudness = new LoudnessEnhancer(0);
            }
            mLoudness.setTargetGain(targetGainMb);
            mLoudness.setEnabled(true);
        } catch (Exception e) {
            Log.w(TAG, "Loudness enhancer unavailable", e);
            releaseLoudness();
        }
    }
}
