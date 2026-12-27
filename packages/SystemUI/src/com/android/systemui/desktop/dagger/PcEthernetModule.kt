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

package com.android.systemui.desktop.dagger

import com.android.systemui.qs.QsEventLogger
import com.android.systemui.qs.pipeline.domain.autoaddable.PcEthernetAutoAddable
import com.android.systemui.qs.pipeline.domain.model.AutoAddable
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.model.TileCategory
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.qs.tiles.PcEthernetTile
import com.android.systemui.qs.tiles.base.shared.model.QSTileConfig
import com.android.systemui.qs.tiles.base.shared.model.QSTileUIConfig
import com.android.systemui.res.R
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.StringKey

/** The ethernet tile of a PC without Wi-Fi hardware, in the place of the Wi-Fi tile. */
@Module
interface PcEthernetModule {

    @Binds
    @IntoMap
    @StringKey(PcEthernetTile.TILE_SPEC)
    fun bindPcEthernetTile(tile: PcEthernetTile): QSTileImpl<*>

    @Binds @IntoSet fun bindPcEthernetAutoAddable(impl: PcEthernetAutoAddable): AutoAddable

    companion object {
        @Provides
        @IntoMap
        @StringKey(PcEthernetTile.TILE_SPEC)
        fun providePcEthernetTileConfig(uiEventLogger: QsEventLogger): QSTileConfig =
            QSTileConfig(
                tileSpec = TileSpec.create(PcEthernetTile.TILE_SPEC),
                uiConfig =
                    QSTileUIConfig.Resource(
                        iconRes = R.drawable.stat_sys_ethernet,
                        labelRes = R.string.ethernet_label,
                    ),
                instanceId = uiEventLogger.getNewInstanceId(),
                category = TileCategory.CONNECTIVITY,
            )
    }
}
