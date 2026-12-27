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
package com.android.systemui.volume.panel.component.appvolume.ui.composable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.PlatformSliderDefaults
import com.android.systemui.res.R
import com.android.systemui.volume.panel.component.appvolume.ui.viewmodel.AppVolumeViewModel
import com.android.systemui.volume.panel.component.volume.ui.composable.VolumeSlider
import com.android.systemui.volume.panel.component.volume.ui.composable.VolumeSliderColors
import com.android.systemui.volume.panel.ui.composable.ComposeVolumePanelUiComponent
import com.android.systemui.volume.panel.ui.composable.VolumePanelComposeScope
import javax.inject.Inject

/** A titled list with one volume slider per app that plays audio (#654). */
class AppVolumeComponent @Inject constructor(private val viewModel: AppVolumeViewModel) :
    ComposeVolumePanelUiComponent {

    @Composable
    override fun VolumePanelComposeScope.Content(modifier: Modifier) {
        val sliders by viewModel.sliders.collectAsStateWithLifecycle()
        if (sliders.isEmpty()) {
            return
        }
        val sliderColors = PlatformSliderDefaults.defaultPlatformSliderColors()
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.pc_app_volume_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            for (sliderViewModel in sliders) {
                key(sliderViewModel.app.uid) {
                    val sliderState by sliderViewModel.slider.collectAsStateWithLifecycle()
                    VolumeSlider(
                        modifier = Modifier.fillMaxWidth(),
                        state = sliderState,
                        onValueChange = { newValue: Float ->
                            sliderViewModel.onValueChanged(sliderState, newValue)
                        },
                        onValueChangeFinished = { sliderViewModel.onValueChangeFinished() },
                        onIconTapped = { sliderViewModel.toggleMuted(sliderState) },
                        sliderColors = sliderColors,
                        hapticsViewModelFactory = null,
                        materialSliderColors = VolumeSliderColors.Defaults,
                    )
                }
            }
        }
    }
}
