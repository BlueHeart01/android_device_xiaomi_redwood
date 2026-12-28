/*
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.dirac;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.preference.PreferenceManager;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serialized controller for the exact same-device Mi Sound effect protocol. */
public final class MiSoundController {
    private static final String TAG = "MiSound";
    public static final int SCENARIO_MUSIC = 1;
    public static final int SCENARIO_MOVIE = 2;
    public static final int SCENARIO_VOCAL = 3;
    public static final int SCENARIO_SMART = 4;
    public static final int SOUND_ID_OFF = 0;
    public static final int SOUND_ID_BALANCED = 1;
    public static final int SOUND_ID_WARM = 2;
    public static final int SOUND_ID_CRYSTAL = 3;
    public static final int SOUND_ID_STAGE = 4;

    public enum Status { AVAILABLE, ACTIVE, UNAVAILABLE, PAUSED, ERROR }
    public enum Route { SPEAKER, WIRED, USB, BLUETOOTH, UNKNOWN }

    private static final String ENABLED = "misound_enabled";
    private static final String LEGACY_ENABLED = "dirac_enable";
    private static final String HEADSET = "misound_headset_type";
    private static final String SCENARIO = "misound_scenario";
    private static final String PRESET = "misound_eq_preset_index";
    private static final String BANDS = "misound_eq_bands";
    private static final String CUSTOM = "misound_eq_custom_bands";
    private static final String SPATIAL = "misound_3d_surround";
    private static final String WIDTH = "misound_surround_level";
    private static final String VOCAL = "misound_vocal_level";
    private static final String HIFI = "misound_hifi";
    private static final String SOUND_ID = "misound_sound_id_profile";

    private static final float[][] SOUND_ID_CURVES = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0},
        {.4f, .4f, 0, .2f, .6f, .5f, 0, 0, 0},
        {2.6f, 1.8f, .4f, 0, .6f, 1.2f, 0, 0, 0},
        {.5f, 0, .6f, 1.8f, 2.6f, 2.2f, 0, 0, 0},
        {2, 1, -.5f, .8f, 2, 2.5f, 0, 0, 0}
    };
    private static final int[] HEADSET_IDS = {
        0, 28, 29, 25, 24, 14, 12, 13, 18, 19, 16, 17, 26, 27, 15, 9, 8,
        4, 10, 11, 5, 2, 1, 20, 21
    };
    private static final AudioAttributes MEDIA = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).build();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static MiSoundController instance;

    private final SharedPreferences prefs;
    private final AudioManager audio;
    private DiracSound effect;
    private boolean listenersRegistered;
    private boolean routeMonitoring;
    private boolean hifiApplied;
    private boolean failed;

    private final AudioManager.OnDevicesForAttributesChangedListener routeListener =
            (attributes, devices) -> reconcileSession();

    private final AudioManager.OnModeChangedListener modeListener = mode -> {
        reconcileSession();
    };
    private final AudioDeviceCallback deviceListener = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) {
            WORKER.execute(MiSoundController.this::reconcileSession);
        }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) {
            WORKER.execute(MiSoundController.this::reconcileSession);
        }
    };

    private MiSoundController(Context context) {
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        audio = context.getSystemService(AudioManager.class);
    }

    public static synchronized MiSoundController get(Context context) {
        if (instance == null) instance = new MiSoundController(context.getApplicationContext());
        return instance;
    }

    /** Never instantiate an effect at boot unless the user had explicitly enabled it. */
    public static void restoreAsync(Context context) {
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                MiSoundController c = get(app);
                synchronized (c) {
                    if (c.requested()) {
                        if (c.normalAudioMode()) c.setEnabled(true);
                        else c.registerListeners();
                    }
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Mi Sound restore unavailable", e);
            }
        });
    }

    public synchronized boolean requested() {
        return prefs.getBoolean(ENABLED, prefs.getBoolean(LEGACY_ENABLED, false));
    }

    private void saveRequested(boolean enable) {
        prefs.edit().putBoolean(ENABLED, enable)
                .putBoolean(LEGACY_ENABLED, enable).apply();
    }

    private boolean normalAudioMode() {
        return audio != null && audio.getMode() == AudioManager.MODE_NORMAL;
    }

    /** Enumeration is read-only and never creates a global output-mix effect. */
    public static boolean isRegistered() {
        try {
            AudioEffect.Descriptor[] descriptors = AudioEffect.queryEffects();
            if (descriptors != null) {
                for (AudioEffect.Descriptor d : descriptors) {
                    if (DiracSound.EFFECT_TYPE_MISOUND.equals(d.uuid)) return true;
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to query Mi Sound", e);
        }
        return false;
    }

    private boolean activeConfirmed() {
        return effect != null && effect.isActiveConfirmed();
    }

    public synchronized Status status() {
        try {
            if (!normalAudioMode()) return Status.PAUSED;
            if (activeConfirmed()) return Status.ACTIVE;
            if (failed || (effect != null)) return Status.ERROR;
            return isRegistered() ? Status.AVAILABLE : Status.UNAVAILABLE;
        } catch (RuntimeException e) {
            return Status.ERROR;
        }
    }

    /** Use actual media routing information, not the list of all attached devices. */
    public synchronized Route route() {
        try {
            if (audio == null) return Route.UNKNOWN;
            List<AudioDeviceInfo> routes = audio.getAudioDevicesForAttributes(MEDIA);
            if (routes.size() != 1) return Route.UNKNOWN;
            switch (routes.get(0).getType()) {
                case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: return Route.SPEAKER;
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES: return Route.WIRED;
                case AudioDeviceInfo.TYPE_USB_ACCESSORY:
                case AudioDeviceInfo.TYPE_USB_DEVICE:
                case AudioDeviceInfo.TYPE_USB_HEADSET: return Route.USB;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLE_HEADSET:
                case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                case AudioDeviceInfo.TYPE_HEARING_AID: return Route.BLUETOOTH;
                default: return Route.UNKNOWN;
            }
        } catch (RuntimeException e) {
            return Route.UNKNOWN;
        }
    }

    private void registerListeners() {
        if (listenersRegistered) return;
        if (audio == null) throw new IllegalStateException("Audio manager unavailable");
        audio.addOnModeChangedListener(WORKER, modeListener);
        try {
            audio.registerAudioDeviceCallback(deviceListener, new Handler(Looper.getMainLooper()));
            listenersRegistered = true;
            try {
                audio.addOnDevicesForAttributesChangedListener(MEDIA, WORKER, routeListener);
                routeMonitoring = true;
            } catch (RuntimeException noPermission) {
                // No permission escalation: Hi-Fi is unavailable without route monitoring.
                Log.w(TAG, "Media route monitoring unavailable; Hi-Fi disabled", noPermission);
            }
        } catch (RuntimeException e) {
            audio.removeOnModeChangedListener(modeListener);
            throw e;
        }
    }

    private void removeListeners() {
        if (!listenersRegistered) return;
        listenersRegistered = false;
        if (routeMonitoring) {
            routeMonitoring = false;
            try { audio.removeOnDevicesForAttributesChangedListener(routeListener); }
            catch (RuntimeException e) { Log.w(TAG, "Route listener removal failed", e); }
        }
        try { audio.unregisterAudioDeviceCallback(deviceListener); }
        catch (RuntimeException e) { Log.w(TAG, "Device listener removal failed", e); }
        try { audio.removeOnModeChangedListener(modeListener); }
        catch (RuntimeException e) { Log.w(TAG, "Mode listener removal failed", e); }
    }

    /** Pause the effect while call/communication mode is active and restore only saved intent. */
    private synchronized void reconcileSession() {
        if (!requested()) return;
        try {
            if (!normalAudioMode()) {
                if (!releaseEffect()) failClosed(null);
                return;
            }
            if (effect == null && !failed) {
                setEnabled(true);
                return;
            }
            if (!activeConfirmed()) {
                failClosed(null);
                return;
            }
            boolean wanted = prefs.getBoolean(HIFI, false) && hifiAvailable();
            if (wanted != hifiApplied) applyHifi(wanted);
        } catch (RuntimeException e) {
            failClosed(e);
        }
    }

    public synchronized boolean setEnabled(boolean enable) {
        if (!enable) {
            boolean previousUnknown = failed && effect == null;
            // Remove persisted intent before cleanup, so queued callbacks cannot re-enable it.
            saveRequested(false);
            boolean ok = releaseEffect();
            removeListeners();
            failed = previousUnknown || !ok;
            return !failed;
        }
        try {
            if (!normalAudioMode() || !isRegistered()) return false;
            if (activeConfirmed()) return true;
            if (!releaseEffect()) throw new IllegalStateException("Previous effect cleanup failed");
            registerListeners();
            effect = new DiracSound(0, 0);
            if (!effect.hasControl()) throw new IllegalStateException("Effect control unavailable");
            effect.setMasterEnabled(true);
            effect.setMusic(1);
            applySaved();
            if (!normalAudioMode() || !activeConfirmed()) {
                throw new IllegalStateException("Mi Sound enable not confirmed");
            }
            saveRequested(true);
            failed = false;
            return true;
        } catch (RuntimeException e) {
            failClosed(e);
            return false;
        }
    }

    private boolean releaseEffect() {
        boolean ok = true;
        // Only clear the Hi-Fi mode this controller actually applied.
        if (hifiApplied) {
            try {
                if (effect != null && effect.hasControl()) effect.setHifiMode(0);
                audio.setParameters("hifi_mode=false");
            } catch (RuntimeException e) {
                ok = false;
                Log.w(TAG, "Hi-Fi cleanup failed", e);
            }
            hifiApplied = false;
        }
        if (effect != null) {
            DiracSound old = effect;
            effect = null;
            try {
                if (old.hasControl()) {
                    try { old.setMusic(0); }
                    finally { old.setMasterEnabled(false); }
                    if (old.getEnabled()) ok = false;
                } else {
                    ok = false;
                }
            } catch (RuntimeException e) {
                ok = false;
                Log.w(TAG, "Effect disable not confirmed", e);
            } finally {
                try { old.release(); }
                catch (RuntimeException e) { ok = false; Log.w(TAG, "Effect release failed", e); }
            }
        }
        return ok;
    }

    private void failClosed(RuntimeException e) {
        if (e != null) Log.w(TAG, "Mi Sound request failed; releasing effect", e);
        saveRequested(false);
        releaseEffect();
        removeListeners();
        failed = true;
    }

    @FunctionalInterface
    private interface Change { void apply(); }

    /** Never persist a setting whose live DSP command was rejected or not acknowledged. */
    private boolean change(Change change, SharedPreferences.Editor editor) {
        try {
            if (!normalAudioMode() || !activeConfirmed()) return false;
            change.apply();
            if (!normalAudioMode() || !activeConfirmed()) {
                throw new IllegalStateException("Effect state changed");
            }
            editor.apply();
            return true;
        } catch (RuntimeException e) {
            failClosed(e);
            return false;
        }
    }

    private void applySaved() {
        effect.setHeadsetType(headset());
        applyScenario(scenario());
        applyBands(bands());
        effect.setSurroundLevel(width());
        effect.setVocalLevel(vocal());
        effect.set3dSurround(spatial() ? 1 : 0);
        applySoundId(soundId());
        if (prefs.getBoolean(HIFI, false) && hifiAvailable()) applyHifi(true);
    }

    private void applyScenario(int value) {
        boolean movie = value == SCENARIO_MOVIE;
        effect.setMode(movie ? 1 : 0);
        effect.setMovie(movie ? 1 : 0);
        effect.setMovieMode(movie ? 1 : 0);
        effect.setScenario(value);
    }

    private void applySoundId(int value) {
        effect.setSoundIdEnable(value == 0 ? 0 : 1);
        if (value == 0) return;
        for (int i = 0; i < DiracSound.SOUND_ID_BAND_COUNT; i++) {
            effect.setSoundIdGain(i, SOUND_ID_CURVES[value][i]);
        }
    }

    private void applyHifi(boolean enabled) {
        if (enabled && !hifiAvailable()) {
            throw new IllegalStateException("Hi-Fi requires wired headphones");
        }
        effect.setHifiMode(enabled ? 1 : 0);
        if (enabled) hifiApplied = true; // mark before the HAL call so failure releases it safely.
        audio.setParameters("hifi_mode=" + enabled);
        String response = audio.getParameters("hifi_mode");
        if (!("hifi_mode=" + enabled).equals(response)) {
            throw new IllegalStateException("Hi-Fi HAL state not confirmed");
        }
        hifiApplied = enabled;
    }

    private void applyBands(float[] values) {
        for (int i = 0; i < DiracSound.EQ_BAND_COUNT; i++) effect.setLevel(i, values[i]);
    }

    public synchronized int headset() {
        int v = prefs.getInt(HEADSET, 0);
        for (int id : HEADSET_IDS) if (v == id) return v;
        return 0;
    }
    public synchronized int scenario() { return clamp(prefs.getInt(SCENARIO, 1), 1, 4); }
    public synchronized int preset() { return clamp(prefs.getInt(PRESET, 0), 0, 8); }
    public synchronized int width() { return clamp(prefs.getInt(WIDTH, 5), 0, 10); }
    public synchronized int vocal() { return clamp(prefs.getInt(VOCAL, 3), 0, 10); }
    public synchronized int soundId() { return clamp(prefs.getInt(SOUND_ID, 0), 0, 4); }
    public synchronized boolean spatial() { return prefs.getBoolean(SPATIAL, false); }
    public synchronized boolean hifi() { return hifiApplied; }
    public synchronized boolean hifiAvailable() {
        return routeMonitoring && route() == Route.WIRED;
    }
    public synchronized float[] bands() { return parseBands(prefs.getString(BANDS, "")); }

    public synchronized boolean setHeadset(int value) {
        for (int id : HEADSET_IDS) if (value == id)
            return change(() -> effect.setHeadsetType(value), prefs.edit().putInt(HEADSET, value));
        return false;
    }
    public synchronized boolean setScenario(int value) {
        if (value < 1 || value > 4) return false;
        return change(() -> applyScenario(value), prefs.edit().putInt(SCENARIO, value));
    }
    public synchronized boolean setWidth(int value) {
        if (value < 0 || value > 10) return false;
        return change(() -> effect.setSurroundLevel(value), prefs.edit().putInt(WIDTH, value));
    }
    public synchronized boolean setVocal(int value) {
        if (value < 0 || value > 10) return false;
        return change(() -> effect.setVocalLevel(value), prefs.edit().putInt(VOCAL, value));
    }
    public synchronized boolean setSoundId(int value) {
        if (value < 0 || value >= SOUND_ID_CURVES.length) return false;
        return change(() -> applySoundId(value), prefs.edit().putInt(SOUND_ID, value));
    }
    public synchronized boolean setSpatial(boolean value) {
        return change(() -> effect.set3dSurround(value ? 1 : 0),
                prefs.edit().putBoolean(SPATIAL, value));
    }
    public synchronized boolean setHifi(boolean value) {
        if (value && !hifiAvailable()) return false;
        return change(() -> applyHifi(value), prefs.edit().putBoolean(HIFI, value));
    }
    public synchronized boolean setBand(int index, float value) {
        if (index < 0 || index >= DiracSound.EQ_BAND_COUNT || !Float.isFinite(value)
                || value < DiracSound.EQ_MIN_DB || value > DiracSound.EQ_MAX_DB) return false;
        float[] next = bands();
        next[index] = value;
        String encoded = encodeBands(next);
        return change(() -> effect.setLevel(index, value), prefs.edit().putInt(PRESET, 0)
                .putString(BANDS, encoded).putString(CUSTOM, encoded));
    }
    public synchronized boolean setPreset(int index, float[] values) {
        if (index < 0 || index > 8 || values == null
                || values.length != DiracSound.EQ_BAND_COUNT) return false;
        float[] next = index == 0 ? parseBands(prefs.getString(CUSTOM, "")) : values.clone();
        for (float v : next) if (!Float.isFinite(v) || v < DiracSound.EQ_MIN_DB
                || v > DiracSound.EQ_MAX_DB) return false;
        SharedPreferences.Editor editor = prefs.edit().putInt(PRESET, index)
                .putString(BANDS, encodeBands(next));
        return change(() -> applyBands(next), editor);
    }
    public synchronized boolean resetEq() {
        float[] next = new float[DiracSound.EQ_BAND_COUNT];
        String encoded = encodeBands(next);
        return change(() -> applyBands(next), prefs.edit().putInt(PRESET, 0)
                .putString(BANDS, encoded).putString(CUSTOM, encoded));
    }

    public static float[] parseBands(String csv) {
        float[] result = new float[DiracSound.EQ_BAND_COUNT];
        if (csv == null) return result;
        String[] parts = csv.split(",");
        for (int i = 0; i < Math.min(parts.length, result.length); i++) {
            try {
                float value = Float.parseFloat(parts[i].trim());
                result[i] = Float.isFinite(value) ? Math.max(DiracSound.EQ_MIN_DB,
                        Math.min(DiracSound.EQ_MAX_DB, value)) : 0f;
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }

    private static String encodeBands(float[] values) {
        StringBuilder encoded = new StringBuilder();
        for (float v : values) {
            if (encoded.length() != 0) encoded.append(',');
            encoded.append(String.format(Locale.US, "%.2f", v));
        }
        return encoded.toString();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
