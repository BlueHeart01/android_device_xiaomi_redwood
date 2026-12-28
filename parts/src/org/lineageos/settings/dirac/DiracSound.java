/*
 * Copyright (C) 2018 The LineageOS Project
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

import android.media.audiofx.AudioEffect;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

public class DiracSound extends AudioEffect {

    public static final int EQ_BANDS = 10;
    public static final float EQ_MAX_DB = 12.0f;

    private static final int DIRACSOUND_PARAM_HEADSET_TYPE = 1;
    private static final int DIRACSOUND_PARAM_EQ_LEVEL = 2;
    private static final int DIRACSOUND_PARAM_MODE = 3;
    private static final int DIRACSOUND_PARAM_MUSIC = 4;
    private static final int DIRACSOUND_PARAM_MOVIE = 5;
    private static final int DIRACSOUND_PARAM_MOVIE_MODE = 7;
    private static final int DIRACSOUND_PARAM_HIFI = 8;
    private static final int DIRACSOUND_PARAM_SCENE = 15;
    private static final int DIRACSOUND_PARAM_SURROUND_LEVEL = 16;
    private static final int DIRACSOUND_PARAM_VOCAL_LEVEL = 17;
    private static final int DIRACSOUND_PARAM_3D_SURROUND = 20;
    private static final int DIRACSOUND_PARAM_ENABLE = 25;

    public static final UUID EFFECT_TYPE_DIRACSOUND =
            UUID.fromString("5b8e36a5-144a-4c38-b1d7-0002a5d5c51b");
    private static final String TAG = "DiracSound";

    public DiracSound(int priority, int audioSession) {
        super(EFFECT_TYPE_NULL, EFFECT_TYPE_DIRACSOUND, priority, audioSession);
    }

    @Override
    public boolean hasControl() {
        try {
            return super.hasControl();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public boolean isNativeEnabled() {
        int[] value = new int[1];
        int count = getParameter(DIRACSOUND_PARAM_ENABLE, value);
        checkStatus(count);
        return count >= 1 && value[0] == 1;
    }

    @Override
    public int setEnabled(boolean enabled) throws IllegalStateException {
        if (!enabled) {
            RuntimeException failure = null;
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException e) {
                failure = e;
            }
            try {
                checkStatus(super.setEnabled(false));
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
            if (failure != null) {
                throw failure;
            }
            return SUCCESS;
        }

        checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 1));
        int status;
        try {
            status = super.setEnabled(true);
        } catch (RuntimeException e) {
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException rollback) {
                if (e != rollback) {
                    e.addSuppressed(rollback);
                }
            }
            throw e;
        }
        if (status != SUCCESS) {
            IllegalStateException failure =
                    new IllegalStateException("Framework enable failed: " + status);
            try {
                checkStatus(setParameter(DIRACSOUND_PARAM_ENABLE, 0));
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
        return SUCCESS;
    }

    public int getMusic() throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        int[] value = new int[1];
        checkStatus(getParameter(DIRACSOUND_PARAM_MUSIC, value));
        return value[0];
    }

    public void setMusic(int enable) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_MUSIC, enable));
    }

    public void setMode(int mode) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_MODE, mode));
    }

    public void setMovie(int enable) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_MOVIE, enable));
    }

    public void setMovieMode(int mode) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_MOVIE_MODE, mode));
    }

    public void setHeadsetType(int type) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_HEADSET_TYPE, type));
    }

    public void setLevel(int band, float level) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        if (band < 0 || band >= EQ_BANDS || Float.isNaN(level) || Float.isInfinite(level)) {
            throw new IllegalArgumentException("Invalid level " + level + " for band " + band);
        }
        float clamped = Math.max(-EQ_MAX_DB, Math.min(EQ_MAX_DB, level));
        // libmisoundfx reads a 9-byte ASCII buffer via std::stof; format with Locale.ROOT + NUL.
        String value = String.format(Locale.ROOT, "%.2f", clamped) + "\0";
        checkStatus(setParameter(new int[]{DIRACSOUND_PARAM_EQ_LEVEL, band},
                value.getBytes(StandardCharsets.US_ASCII)));
    }

    public void setHifiMode(int mode) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_HIFI, mode));
    }

    public void setScenario(int scene) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_SCENE, scene));
    }

    public void setSurroundLevel(int level) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_SURROUND_LEVEL, level));
    }

    public void setVocalLevel(int level) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_VOCAL_LEVEL, level));
    }

    public void set3dSurround(boolean enabled) throws IllegalStateException,
            IllegalArgumentException, UnsupportedOperationException,
            RuntimeException {
        checkStatus(setParameter(DIRACSOUND_PARAM_3D_SURROUND, enabled ? 1 : 0));
    }
}