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

package com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel

import com.android.systemui.common.shared.model.Icon
import com.android.systemui.haptics.slider.SliderHapticFeedbackFilter
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeApp
import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeInteractor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Slider of one app in the per-app volume list (#654). The icon tap mutes and unmutes it. */
class AppVolumeSliderViewModel(
    val app: AppVolumeApp,
    private val interactor: AppVolumeInteractor,
    private val toggleMuteDescription: String,
) : SliderViewModel {

    private val icon = Icon.Loaded(drawable = app.icon, contentDescription = null)
    private var levelBeforeMute = app.percent.takeIf { it > 0 } ?: MAX_PERCENT
    private val state = MutableStateFlow<SliderState>(stateOf(app.percent))

    override val slider: StateFlow<SliderState> = state.asStateFlow()

    override fun onValueChanged(state: SliderState, newValue: Float) {
        setLevel(newValue.roundToInt())
    }

    override fun onValueChangeFinished() {
        val level = state.value.value.roundToInt()
        if (level > 0) {
            levelBeforeMute = level
        }
    }

    override fun toggleMuted(state: SliderState) {
        val level = this.state.value.value.roundToInt()
        if (level == 0) {
            setLevel(levelBeforeMute)
            return
        }
        levelBeforeMute = level
        setLevel(0)
    }

    override fun getSliderHapticsViewModelFactory(): SliderHapticsViewModel.Factory? = null

    private fun setLevel(level: Int) {
        val percent = level.coerceIn(0, MAX_PERCENT)
        state.value = stateOf(percent)
        interactor.setVolume(app, percent)
    }

    private fun stateOf(percent: Int): SliderState =
        State(
            value = percent.toFloat(),
            icon = icon,
            label = app.label,
            a11yClickDescription = toggleMuteDescription,
        )

    private data class State(
        override val value: Float,
        override val icon: Icon.Loaded?,
        override val label: String,
        override val a11yClickDescription: String?,
    ) : SliderState {
        override val valueRange: ClosedFloatingPointRange<Float>
            get() = 0f..MAX_PERCENT.toFloat()

        override val step: Float
            get() = 1f

        override val hapticFilter: SliderHapticFeedbackFilter
            get() = SliderHapticFeedbackFilter()

        override val isEnabled: Boolean
            get() = true

        override val disabledMessage: String?
            get() = null

        override val isMutable: Boolean
            get() = true

        override val a11yContentDescription: String
            get() = label

        override val a11yStateDescription: String?
            get() = "${value.roundToInt()}%"
    }

    private companion object {
        const val MAX_PERCENT = 100
    }
}
