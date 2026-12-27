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

package com.android.systemui.qs.pipeline.domain.autoaddable

import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.qs.pipeline.domain.model.AutoAddSignal
import com.android.systemui.qs.pipeline.domain.model.AutoAddSignal.AutoAddSize
import com.android.systemui.qs.pipeline.domain.model.AutoAddTracking
import com.android.systemui.qs.pipeline.domain.model.AutoAddable
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.tiles.PcEthernetTile
import com.android.systemui.statusbar.pipeline.wifi.data.repository.PcWifiPresence
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * [AutoAddable] for [PcEthernetTile.TILE_SPEC]: adds the tile once, first, on a PC without Wi-Fi
 * hardware (also on installs from before it existed, whose list has the Wi-Fi tile). Removed by the
 * user, it stays removed.
 */
@SysUISingleton
class PcEthernetAutoAddable
@Inject
constructor(
    private val wifiPresence: PcWifiPresence,
    @Background private val bgDispatcher: CoroutineDispatcher,
) : AutoAddable {

    private val spec = TileSpec.create(PcEthernetTile.TILE_SPEC)

    override fun autoAddSignal(userId: Int): Flow<AutoAddSignal> =
        wifiPresence.present
            .filter { present -> !present }
            .map { AutoAddSignal.Add(spec, position = 0, size = AutoAddSize.LARGE) }
            .flowOn(bgDispatcher)

    override val autoAddTracking: AutoAddTracking = AutoAddTracking.IfNotAdded(spec)

    override val description = "PcEthernetAutoAddable ($autoAddTracking)"
}
