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

package com.android.systemui.statusbar.pipeline.wifi.data.repository

import android.os.SystemProperties
import java.io.File
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * Whether this PC has Wi-Fi hardware. The image declares Wi-Fi for every PC, so the device says what
 * it really found (vendor.pc.wifi.present, set from /sys/class/ieee80211). Until the device has
 * said (it waits a few seconds for drivers at boot), the same directory is read here, so the tiles
 * built when SystemUI starts already know; when it cannot be read, Wi-Fi counts as present.
 */
@SysUISingleton
class PcWifiPresence @Inject constructor() {

    fun isPresent(): Boolean =
        SystemProperties.get(PROP).ifEmpty { null }?.toBoolean() ?: hasWifiAdapter()

    // A phy stays while Wi-Fi is turned off, unlike wlan0.
    private fun hasWifiAdapter(): Boolean =
        File(PHY_DIR).list()?.let { it.isNotEmpty() } ?: true

    /** Follows a Wi-Fi adapter that appears or goes away after boot (a USB dongle). */
    val present: Flow<Boolean> =
        flow {
                while (true) {
                    emit(isPresent())
                    delay(POLL_MS)
                }
            }
            .distinctUntilChanged()

    private companion object {
        const val PROP = "vendor.pc.wifi.present"
        const val POLL_MS = 5000L
        const val PHY_DIR = "/sys/class/ieee80211"
    }
}
