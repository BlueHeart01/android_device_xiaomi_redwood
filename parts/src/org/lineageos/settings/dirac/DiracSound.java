/*
 * Copyright (C) 2018-2026 The LineageOS Project
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dirac;

import android.media.audiofx.AudioEffect;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Low-level wrapper over vendor libmisoundfx.so (UUID 5b8e36a5-144a-4c38-b1d7-0002a5d5c51b).
 *
 * All parameter IDs and payload formats match redwood's HyperOS libmisoundfx.so:
 * - 10-band GEQ (indices 0..9, ASCII float <= 7 chars, -6.00..+6.00)
 * - Scenario (1=Music, 2=Movie/Video, 3=Vocal, 4=Smart), Mode (3), Movie (5, 7)
 * - 3D Surround (20), Surround width (16), Vocal clarity (17)
 * - SoundID gains (23, indices 0..8) and toggle (24)
 * - Master enable (25) alongside AudioEffect.setEnabled()
 */
public class DiracSound extends AudioEffect {

    private static final String TAG = "DiracSound";

    public static final int PARAM_HEADSET_TYPE = 1;
    public static final int PARAM_EQ_LEVEL = 2;
    public static final int PARAM_MODE = 3;
    public static final int PARAM_MUSIC = 4;
    public static final int PARAM_MOVIE = 5;
    public static final int PARAM_MOVIE_MODE = 7;
    public static final int PARAM_HIFI = 8;
    public static final int PARAM_SCENARIO = 15;
    public static final int PARAM_SURROUND_LEVEL = 16;
    public static final int PARAM_VOCAL_LEVEL = 17;
    public static final int PARAM_3D_SURROUND = 20;
    public static final int PARAM_SOUND_ID_GAIN = 23;
    public static final int PARAM_SOUND_ID_ENABLE = 24;
    public static final int PARAM_ENABLE = 25;

    public static final int EQ_BAND_COUNT = 10;
    public static final int SOUND_ID_BAND_COUNT = 9;
    public static final float EQ_MIN_DB = -6.0f;
    public static final float EQ_MAX_DB = 6.0f;

    public static final UUID EFFECT_TYPE_MISOUND =
            UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");

    public DiracSound(int priority, int audioSession) {
        super(EFFECT_TYPE_NULL, EFFECT_TYPE_MISOUND, priority, audioSession);
    }

    public boolean isHealthy() {
        try {
            return hasControl();
        } catch (IllegalStateException e) {
            Log.d(TAG, "MiSound AudioEffect lost control", e);
            return false;
        }
    }

    public void setMasterEnabled(boolean enable) {
        if (enable) {
            checkStatus(setEnabled(true));
            setIntParam(PARAM_ENABLE, 1);
        } else {
            try {
                setIntParam(PARAM_ENABLE, 0);
            } finally {
                checkStatus(setEnabled(false));
            }
        }
    }

    /** A successful transport read and enabled framework state are mandatory. */
    public boolean isActiveConfirmed() {
        if (!hasControl() || !getEnabled()) return false;
        int[] value = new int[1];
        if (getParameter(PARAM_MUSIC, value) != 1) {
            throw new IllegalStateException("Mi Sound music-state readback failed");
        }
        return value[0] == 1;
    }

    public void setMusic(int enable) {
        setIntParam(PARAM_MUSIC, enable);
    }

    public void setMode(int mode) {
        setIntParam(PARAM_MODE, mode);
    }

    public void setMovie(int enable) {
        setIntParam(PARAM_MOVIE, enable);
    }

    public void setMovieMode(int mode) {
        setIntParam(PARAM_MOVIE_MODE, mode);
    }

    public void setHeadsetType(int type) {
        setIntParam(PARAM_HEADSET_TYPE, type);
        requireIntReadback(PARAM_HEADSET_TYPE, type);
    }

    public void setLevel(int band, float level) {
        if (band < 0 || band >= EQ_BAND_COUNT) {
            return;
        }
        float clamped = Float.isFinite(level) ? Math.max(EQ_MIN_DB, Math.min(EQ_MAX_DB, level)) : 0f;
        setBandFloatParam(PARAM_EQ_LEVEL, band, clamped);
    }

    public void setHifiMode(int mode) {
        setIntParam(PARAM_HIFI, mode);
    }

    public void setScenario(int scenario) {
        setIntParam(PARAM_SCENARIO, scenario);
        requireIntReadback(PARAM_SCENARIO, scenario);
    }

    public void setSurroundLevel(int level) {
        setIntParam(PARAM_SURROUND_LEVEL, Math.max(0, Math.min(10, level)));
    }

    public void setVocalLevel(int level) {
        setIntParam(PARAM_VOCAL_LEVEL, Math.max(0, Math.min(10, level)));
    }

    public void set3dSurround(int enable) {
        setIntParam(PARAM_3D_SURROUND, enable != 0 ? 1 : 0);
    }

    public void setSoundIdEnable(int enable) {
        setIntParam(PARAM_SOUND_ID_ENABLE, enable != 0 ? 1 : 0);
    }

    public void setSoundIdGain(int band, float gain) {
        if (band < 0 || band >= SOUND_ID_BAND_COUNT) {
            return;
        }
        float clamped = Float.isFinite(gain) ? Math.max(EQ_MIN_DB, Math.min(EQ_MAX_DB, gain)) : 0f;
        setBandFloatParam(PARAM_SOUND_ID_GAIN, band, clamped);
    }

    private void setIntParam(int param, int value) {
        checkStatus(setParameter(param, value));
    }

    private void requireIntReadback(int param, int expected) {
        int[] value = new int[1];
        if (getParameter(param, value) != 1 || value[0] != expected) {
            throw new IllegalStateException("Mi Sound parameter readback failed: " + param);
        }
    }

    private void setBandFloatParam(int param, int index, float value) {
        // Keep ASCII string <= 7 bytes so libmisoundfx's inline std::string buffer never truncates.
        String formatted = String.format(Locale.US, "%.2f", value);
        checkStatus(setParameter(new int[]{param, index},
                formatted.getBytes(StandardCharsets.US_ASCII)));
    }
}
