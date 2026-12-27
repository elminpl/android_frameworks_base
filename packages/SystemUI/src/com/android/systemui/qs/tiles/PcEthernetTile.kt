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

package com.android.systemui.qs.tiles

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.widget.Button
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.internal.logging.MetricsLogger
import com.android.systemui.animation.Expandable
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.plugins.qs.QSTile
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.qs.QSHost
import com.android.systemui.qs.QsEventLogger
import com.android.systemui.qs.logging.QSLogger
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.res.R
import com.android.systemui.statusbar.pipeline.ethernet.domain.EthernetInteractor
import com.android.systemui.statusbar.pipeline.wifi.data.repository.PcWifiPresence
import javax.inject.Inject
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch

/**
 * Quick settings tile of a PC without Wi-Fi hardware: the state of the wired connection, in the
 * place of the Wi-Fi tile. Read only; a tap opens the network settings.
 */
class PcEthernetTile
@Inject
constructor(
    host: QSHost,
    uiEventLogger: QsEventLogger,
    @Background backgroundLooper: Looper,
    @Main mainHandler: Handler,
    falsingManager: FalsingManager,
    metricsLogger: MetricsLogger,
    statusBarStateController: StatusBarStateController,
    activityStarter: ActivityStarter,
    qsLogger: QSLogger,
    ethernetInteractor: EthernetInteractor,
    private val wifiPresence: PcWifiPresence,
) :
    QSTileImpl<QSTile.State>(
        host,
        uiEventLogger,
        backgroundLooper,
        mainHandler,
        falsingManager,
        metricsLogger,
        statusBarStateController,
        activityStarter,
        qsLogger,
    ) {

    private var connection: Icon.Resource? = null

    init {
        lifecycle.coroutineScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                ethernetInteractor.icon.collect {
                    connection = it
                    refreshState()
                }
            }
        }
    }

    override fun isAvailable(): Boolean = !wifiPresence.isPresent()

    override fun newTileState(): QSTile.State = QSTile.State()

    override fun handleClick(expandable: Expandable?) {
        mActivityStarter.postStartActivityDismissingKeyguard(longClickIntent, 0)
    }

    override fun getLongClickIntent(): Intent = Intent(Settings.ACTION_WIRELESS_SETTINGS)

    override fun getTileLabel(): CharSequence = mContext.getString(R.string.ethernet_label)

    override fun handleUpdateState(state: QSTile.State, arg: Any?) {
        val connected = connection != null
        state.state = if (connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        state.label = tileLabel
        state.secondaryLabel =
            mContext.getString(
                if (connected) R.string.quick_settings_connected
                else R.string.quick_settings_pc_ethernet_disconnected
            )
        state.contentDescription = "${state.label}, ${state.secondaryLabel}"
        state.icon =
            maybeLoadResourceIcon(connection?.resId ?: R.drawable.stat_sys_ethernet)
        state.expandedAccessibilityClassName = Button::class.java.name
    }

    companion object {
        const val TILE_SPEC = "ethernet"
    }
}
