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
package com.android.systemui.volume.panel.component.appvolume.ui.viewmodel

import android.content.Context
import com.android.systemui.res.R
import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeInteractor
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AppVolumeSliderViewModel
import com.android.systemui.volume.panel.dagger.scope.VolumePanelScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

/** One slider per app that plays audio, kept across list updates so a drag is not lost. */
@VolumePanelScope
class AppVolumeViewModel
@Inject
constructor(
    private val context: Context,
    private val interactor: AppVolumeInteractor,
    @VolumePanelScope private val coroutineScope: CoroutineScope,
) {

    val sliders: StateFlow<List<AppVolumeSliderViewModel>> =
        interactor.apps
            .scan(emptyList<AppVolumeSliderViewModel>()) { current, apps ->
                apps.map { app ->
                    current.find { it.app.uid == app.uid }
                        ?: AppVolumeSliderViewModel(
                            app = app,
                            interactor = interactor,
                            toggleMuteDescription =
                                context.getString(R.string.pc_app_volume_toggle_mute, app.label),
                        )
                }
            }
            .stateIn(coroutineScope, SharingStarted.Eagerly, emptyList())
}
