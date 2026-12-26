/*
 * Copyright (C) 2026 The LineageOS for PCs Project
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
package com.android.internal.pc;

import android.annotation.NonNull;
import android.annotation.Nullable;

import java.util.Map;

/**
 * The phone hardware a marked app sees with the ARM processor option: the SoC. A profile may set
 * its own values with the same keys; without them (or with "This PC") the defaults below apply.
 *
 * <p>The defaults are a Snapdragon 8 Gen 2 phone (SM8550, platform "kalama"), the values such
 * phones report in {@code ro.soc.*}, {@code ro.board.platform} and {@code Build.BOARD}. Not
 * checked on a real device by us.
 *
 * @hide
 */
final class PhoneHardware {
    /** Profile key, system property it fills, default value. */
    private static final String[][] SOC = {
        {"SoC.Manufacturer", "ro.soc.manufacturer", "QTI"},
        {"SoC.Model", "ro.soc.model", "SM8550"},
        {"Board.Platform", "ro.board.platform", "kalama"},
        {"Build.BOARD", "ro.product.board", "kalama"},
    };

    private PhoneHardware() {}

    /** Puts the SoC properties of the profile, or the defaults, into {@code props}. */
    static void putSoc(@NonNull Map<String, String> props,
            @Nullable DeviceProfile profile) {
        for (String[] entry : SOC) {
            props.put(entry[1], get(profile, entry[0], entry[2]));
        }
    }

    /** The profile's value for {@code key}, or {@code fallback} when it has none. */
    @NonNull
    static String get(@Nullable DeviceProfile profile, @NonNull String key,
            @NonNull String fallback) {
        final String value = profile == null ? null : profile.get(key);
        return value == null ? fallback : value;
    }
}
