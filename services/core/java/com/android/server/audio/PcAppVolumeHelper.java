/*
 * Copyright (C) 2026 The LineageOS Project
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

package com.android.server.audio;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.UserIdInt;
import android.content.ContentResolver;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.Log;
import android.util.MathUtils;
import android.util.SparseArray;

import com.android.internal.annotations.GuardedBy;

import java.io.PrintWriter;
import java.util.Map;

/**
 * Per-app volume of the PC desktop (#654).
 *
 * <p>The level of each package is a percentage kept per user in
 * {@link #SETTING} as {@code package:percent} pairs separated by commas. Packages without an
 * entry play at 100%. The level becomes a gain that {@link PlaybackActivityMonitor} applies to
 * every player of the app through a system VolumeShaper, so it multiplies with the volume the
 * app sets itself and with ducking.
 */
/*package*/ final class PcAppVolumeHelper {
    private static final String TAG = "AS.PcAppVolume";

    /*package*/ static final String SETTING = "pc_app_volumes";
    /*package*/ static final int MAX_PERCENT = 100;

    private final ContentResolver mContentResolver;
    private final Object mLock = new Object();

    /** Levels by user, then by package. Loaded from the setting on first use. */
    @GuardedBy("mLock")
    private final SparseArray<ArrayMap<String, Integer>> mLevels = new SparseArray<>();

    /** Package of each player uid, filled when the player registers. */
    @GuardedBy("mLock")
    private final SparseArray<String> mUidPackages = new SparseArray<>();

    PcAppVolumeHelper(@NonNull ContentResolver contentResolver) {
        mContentResolver = contentResolver;
    }

    /** Called outside the player lock, so the gain lookup never touches settings or packages. */
    void onPlayerTracked(int uid, @Nullable String[] packages) {
        // System players can register before SettingsProvider is up, and they keep 100% anyway.
        if (!UserHandle.isApp(uid) || packages == null || packages.length == 0) {
            return;
        }
        final int userId = UserHandle.getUserId(uid);
        synchronized (mLock) {
            mUidPackages.put(uid, packages[0]);
            levelsLocked(userId);
        }
    }

    int getPercent(@NonNull String packageName, @UserIdInt int userId) {
        synchronized (mLock) {
            return levelsLocked(userId).getOrDefault(packageName, MAX_PERCENT);
        }
    }

    void setPercent(@NonNull String packageName, @UserIdInt int userId, int uid, int percent) {
        final int level = MathUtils.constrain(percent, 0, MAX_PERCENT);
        final String saved;
        synchronized (mLock) {
            final ArrayMap<String, Integer> levels = levelsLocked(userId);
            if (level == MAX_PERCENT) {
                levels.remove(packageName);
            } else {
                levels.put(packageName, level);
            }
            if (uid >= 0) {
                mUidPackages.put(uid, packageName);
            }
            saved = serialize(levels);
        }
        Settings.Secure.putStringForUser(mContentResolver, SETTING, saved, userId);
    }

    /** Gain of the players of this uid, 1 when the app has no level of its own. */
    float getGainForUid(int uid) {
        synchronized (mLock) {
            final String packageName = mUidPackages.get(uid);
            if (packageName == null) {
                return 1.f;
            }
            final ArrayMap<String, Integer> levels = mLevels.get(UserHandle.getUserId(uid));
            if (levels == null) {
                return 1.f;
            }
            return toGain(levels.getOrDefault(packageName, MAX_PERCENT));
        }
    }

    /** Whether this uid has a level below 100%, so its new players need the shaper. */
    boolean hasLevel(int uid) {
        return getGainForUid(uid) < 1.f;
    }

    /** Cubic curve, so the slider feels even across its range like the stream sliders. */
    static float toGain(int percent) {
        final float linear = MathUtils.constrain(percent, 0, MAX_PERCENT) / (float) MAX_PERCENT;
        return linear * linear * linear;
    }

    void dump(PrintWriter pw) {
        synchronized (mLock) {
            pw.println("\nPC app volume:");
            for (int i = 0; i < mLevels.size(); i++) {
                pw.println("  user " + mLevels.keyAt(i) + ": " + serialize(mLevels.valueAt(i)));
            }
        }
    }

    @GuardedBy("mLock")
    private ArrayMap<String, Integer> levelsLocked(@UserIdInt int userId) {
        ArrayMap<String, Integer> levels = mLevels.get(userId);
        if (levels == null) {
            levels = parse(Settings.Secure.getStringForUser(mContentResolver, SETTING, userId));
            mLevels.put(userId, levels);
        }
        return levels;
    }

    private static ArrayMap<String, Integer> parse(@Nullable String saved) {
        final ArrayMap<String, Integer> levels = new ArrayMap<>();
        if (TextUtils.isEmpty(saved)) {
            return levels;
        }
        for (String entry : saved.split(",")) {
            final int colon = entry.lastIndexOf(':');
            if (colon <= 0) {
                continue;
            }
            try {
                final int level = Integer.parseInt(entry.substring(colon + 1));
                levels.put(entry.substring(0, colon), MathUtils.constrain(level, 0, MAX_PERCENT));
            } catch (NumberFormatException e) {
                Log.w(TAG, "Ignoring bad entry " + entry);
            }
        }
        return levels;
    }

    private static String serialize(ArrayMap<String, Integer> levels) {
        final StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Integer> entry : levels.entrySet()) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(entry.getKey()).append(':').append(entry.getValue());
        }
        return out.toString();
    }
}
