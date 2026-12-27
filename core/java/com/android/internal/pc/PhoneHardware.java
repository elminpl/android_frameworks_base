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
import android.os.SystemProperties;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Slog;

import java.util.Locale;
import java.util.Map;

/**
 * The phone hardware a marked app sees with the ARM processor option (the SoC) and with the phone
 * GPU option (#636). A profile may set its own values with the same keys; without them (or with
 * "This PC") the defaults below apply.
 *
 * <p>The defaults are a Snapdragon 8 Gen 2 phone: SM8550, platform "kalama", Adreno 740. The SoC
 * values are the ones such phones report in {@code ro.soc.*}, {@code ro.board.platform} and
 * {@code Build.BOARD}; the GPU values follow the strings and IDs Qualcomm's driver reports
 * (vendor 0x5143). Not checked on a real device by us.
 *
 * @hide
 */
final class PhoneHardware {
    private static final String TAG = "PcMobileMode";

    /** Profile key, system property it fills, default value. */
    private static final String[][] SOC = {
        {"SoC.Manufacturer", "ro.soc.manufacturer", "QTI"},
        {"SoC.Model", "ro.soc.model", "SM8550"},
        {"Board.Platform", "ro.board.platform", "kalama"},
        {"Build.BOARD", "ro.product.board", "kalama"},
    };

    private static final String GPU_VENDOR = "GPU.Vendor";
    private static final String GPU_RENDERER = "GPU.Renderer";
    private static final String GPU_VK_DEVICE_ID = "GPU.VkDeviceID";
    private static final String GPU_VK_DRIVER_NAME = "GPU.VkDriverName";

    /** Profile key and its default, for the GPU. */
    private static final String[][] GPU_DEFAULTS = {
        {GPU_VENDOR, "Qualcomm"},
        {GPU_RENDERER, "Adreno (TM) 740"},
        {"GPU.GlVersionInfo", "V@0676.0"},
        {"GPU.VkVendorID", "0x5143"},
        {GPU_VK_DEVICE_ID, "0x43050a01"},
        // VK_DRIVER_ID_QUALCOMM_PROPRIETARY
        {"GPU.VkDriverID", "8"},
        {GPU_VK_DRIVER_NAME, "Qualcomm Technologies Inc. Adreno Vulkan Driver"},
        {"GPU.VkDriverInfo", "Driver Build: 0676.0"},
        // 512.676.0 in VK_MAKE_VERSION
        {"GPU.VkDriverVersion", "0x802a4000"},
    };

    /**
     * Environment variable of the app process and the profile key that fills it. Mesa (our fork)
     * reads them when the app first uses GL or Vulkan, after this ran: GL_VENDOR and GL_RENDERER
     * through its driconf options, the rest through MESA_*_OVERRIDE.
     */
    private static final String[][] GPU_ENV = {
        {"force_gl_vendor", GPU_VENDOR},
        {"force_gl_renderer", GPU_RENDERER},
        {"MESA_GL_VERSION_INFO_OVERRIDE", "GPU.GlVersionInfo"},
        {"MESA_VK_VENDOR_ID_OVERRIDE", "GPU.VkVendorID"},
        {"MESA_VK_DEVICE_ID_OVERRIDE", GPU_VK_DEVICE_ID},
        {"MESA_VK_DEVICE_NAME_OVERRIDE", GPU_RENDERER},
        {"MESA_VK_DRIVER_ID_OVERRIDE", "GPU.VkDriverID"},
        {"MESA_VK_DRIVER_NAME_OVERRIDE", GPU_VK_DRIVER_NAME},
        {"MESA_VK_DRIVER_INFO_OVERRIDE", "GPU.VkDriverInfo"},
        {"MESA_VK_DRIVER_VERSION_OVERRIDE", "GPU.VkDriverVersion"},
    };

    /**
     * Properties of this PC that no phone has, the traces of the ARM translator and of an
     * emulator (#653), and what a phone answers instead. An empty value hides the property: the
     * Java side reads "" as for a missing one, and the zygote's property overlay removes it.
     * Nothing in the app process needs them after the fork: the native bridge was loaded by the
     * zygote at boot from {@code ro.dalvik.vm.native.bridge}, and ARM executables run through
     * binfmt_misc, set up by init. {@code ro.dalvik.vm.isa.*} stay: the app's own process reads
     * them to find the ISA of its secondary dex code.
     */
    private static final String[][] PHONE_TRACES = {
        {"ro.dalvik.vm.native.bridge", "0"},
        {"ro.enable.native.bridge.exec", ""},
        {"ro.berberis.version", ""},
        {"ro.kernel.qemu", ""},
        {"ro.boot.qemu", ""},
    };

    private static final String PLATFORM = "ro.board.platform";
    private static final String VULKAN_HAL = "ro.hardware.vulkan";

    private PhoneHardware() {}

    /** Puts the SoC properties of the profile, or the defaults, into {@code props}. */
    static void putSoc(@NonNull Map<String, String> props, @Nullable DeviceProfile profile) {
        for (String[] entry : SOC) {
            props.put(entry[1], get(profile, entry[0], entry[2]));
        }
        keepVulkanDriver(props);
    }

    /**
     * Puts what else a phone shows next to its ARM processor (#653): the boot hardware name of
     * the profile, a phone's build characteristics and no translator or emulator traces.
     */
    static void putPhoneTraits(@NonNull Map<String, String> props,
            @Nullable DeviceProfile profile) {
        for (String[] entry : PHONE_TRACES) {
            if (!entry[1].isEmpty() || !SystemProperties.get(entry[0]).isEmpty()) {
                props.put(entry[0], entry[1]);
            }
        }
        final String hardware = profile == null ? null : profile.get("Build.HARDWARE");
        if (hardware != null) {
            props.put("ro.boot.hardware", hardware);
        }
        // "desktop" on this PC; a phone build says "default" (or what its profile says). A
        // desktop profile (a Googlebook) keeps it.
        if (profile == null || !profile.isDesktop()) {
            props.put("ro.build.characteristics",
                    get(profile, "Build.CHARACTERISTICS", "default"));
        }
    }

    // The Vulkan loader of the app process picks its driver by ro.hardware.vulkan and, when that
    // is empty (this PC), by ro.board.platform. With the phone's platform the app would find no
    // driver, so the real platform moves to ro.hardware.vulkan, the property it reads first.
    private static void keepVulkanDriver(@NonNull Map<String, String> props) {
        final String real = SystemProperties.get(PLATFORM);
        if (SystemProperties.get(VULKAN_HAL).isEmpty() && !real.isEmpty()
                && !real.equals(props.get(PLATFORM))) {
            props.put(VULKAN_HAL, real);
        }
    }

    /**
     * Shows this app process the phone GPU of the profile, or the default one, before any app
     * code runs. An app on ANGLE reads ANGLE's strings, built here like ANGLE builds them on a
     * phone; Mesa keeps the real Vulkan values for ANGLE itself, which picks its driver
     * workarounds by them.
     */
    static void applyGpu(@Nullable DeviceProfile profile) {
        for (String[] entry : GPU_ENV) {
            setenv(entry[0], getGpu(profile, entry[1]));
        }
        final String vendor = getGpu(profile, GPU_VENDOR);
        setenv("ANGLE_GL_VENDOR", "Google Inc. (" + vendor + ")");
        setenv("ANGLE_GL_RENDERER", "ANGLE (" + vendor + ", Vulkan 1.3 ("
                + getGpu(profile, GPU_RENDERER) + " (" + formatDeviceId(profile) + ")), "
                + getGpu(profile, GPU_VK_DRIVER_NAME) + ")");
    }

    // ANGLE writes the device ID as 0x followed by 8 upper case digits.
    private static String formatDeviceId(@Nullable DeviceProfile profile) {
        final String raw = getGpu(profile, GPU_VK_DEVICE_ID);
        try {
            return String.format(Locale.ROOT, "0x%08X", Long.decode(raw));
        } catch (NumberFormatException e) {
            return raw;
        }
    }

    private static void setenv(String name, String value) {
        try {
            Os.setenv(name, value, true);
        } catch (ErrnoException e) {
            Slog.w(TAG, "Cannot set " + name, e);
        }
    }

    @NonNull
    private static String getGpu(@Nullable DeviceProfile profile, @NonNull String key) {
        for (String[] entry : GPU_DEFAULTS) {
            if (entry[0].equals(key)) {
                return get(profile, key, entry[1]);
            }
        }
        throw new IllegalArgumentException("No GPU default for " + key);
    }

    /** The profile's value for {@code key}, or {@code fallback} when it has none. */
    @NonNull
    static String get(@Nullable DeviceProfile profile, @NonNull String key,
            @NonNull String fallback) {
        final String value = profile == null ? null : profile.get(key);
        return value == null ? fallback : value;
    }
}
