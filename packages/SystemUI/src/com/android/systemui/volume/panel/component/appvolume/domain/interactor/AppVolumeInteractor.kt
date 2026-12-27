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

package com.android.systemui.volume.panel.component.appvolume.domain.interactor

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Process
import android.os.UserHandle
import android.util.Log
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.volume.panel.dagger.scope.VolumePanelScope
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** An app with a player, shown with its own slider in the volume panel (#654). */
data class AppVolumeApp(
    val uid: Int,
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val percent: Int,
) {
    val userId: Int
        get() = UserHandle.getUserId(uid)
}

/**
 * Lists the apps that play audio while the volume panel is open and changes their volume.
 *
 * An app joins the list when one of its players starts and stays while it still has a player,
 * so its slider does not vanish when it pauses under the pointer. The level lives in
 * AudioService, which scales every player of the app and keeps the level for the user.
 */
@VolumePanelScope
class AppVolumeInteractor
@Inject
constructor(
    private val context: Context,
    private val audioManager: AudioManager,
    @Background private val backgroundCoroutineContext: CoroutineContext,
    @VolumePanelScope private val coroutineScope: CoroutineScope,
) {

    private val changes =
        MutableSharedFlow<Pair<AppVolumeApp, Int>>(
            extraBufferCapacity = 64,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    val apps: StateFlow<List<AppVolumeApp>> =
        playbackConfigurations()
            .scan(emptyList<AppVolumeApp>()) { shown, configs ->
                withContext(backgroundCoroutineContext) { updateApps(shown, configs) }
            }
            .distinctUntilChanged()
            .stateIn(coroutineScope, SharingStarted.Eagerly, emptyList())

    init {
        coroutineScope.launch(context = backgroundCoroutineContext) {
            changes.collect { (app, percent) -> saveVolume(app, percent) }
        }
    }

    fun setVolume(app: AppVolumeApp, percent: Int) {
        changes.tryEmit(app to percent)
    }

    private fun saveVolume(app: AppVolumeApp, percent: Int) {
        try {
            audioManager.setPcAppVolume(app.packageName, app.userId, percent)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not set the volume of ${app.packageName}", e)
        }
    }

    private fun playbackConfigurations(): Flow<List<AudioPlaybackConfiguration>> = callbackFlow {
        val callback =
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(
                    configs: MutableList<AudioPlaybackConfiguration>
                ) {
                    trySend(configs.toList())
                }
            }
        audioManager.registerAudioPlaybackCallback(callback, null)
        trySend(audioManager.activePlaybackConfigurations)
        awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
    }

    private fun updateApps(
        shown: List<AppVolumeApp>,
        configs: List<AudioPlaybackConfiguration>,
    ): List<AppVolumeApp> {
        val appConfigs = configs.filter { isAppUid(it.clientUid) }
        val withPlayer = appConfigs.mapTo(HashSet()) { it.clientUid }
        val kept = shown.filter { it.uid in withPlayer }
        val keptUids = kept.mapTo(HashSet()) { it.uid }
        val started =
            appConfigs
                .filter { it.playerState == AudioPlaybackConfiguration.PLAYER_STATE_STARTED }
                .mapTo(LinkedHashSet()) { it.clientUid }
        val added = started.filter { it !in keptUids }.mapNotNull(::loadApp)
        return (kept + added).sortedBy { it.label.lowercase() }
    }

    private fun isAppUid(uid: Int): Boolean = UserHandle.isApp(uid) && uid != Process.myUid()

    private fun loadApp(uid: Int): AppVolumeApp? {
        val packageManager = context.packageManager
        val packageName = packageManager.getPackagesForUid(uid)?.firstOrNull() ?: return null
        val userId = UserHandle.getUserId(uid)
        return try {
            val info = packageManager.getApplicationInfoAsUser(packageName, 0, userId)
            AppVolumeApp(
                uid = uid,
                packageName = packageName,
                label = packageManager.getApplicationLabel(info).toString(),
                icon =
                    packageManager.getUserBadgedIcon(
                        packageManager.getApplicationIcon(info),
                        UserHandle.of(userId),
                    ),
                percent = audioManager.getPcAppVolume(packageName, userId),
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read the volume of $packageName", e)
            null
        }
    }

    private companion object {
        const val TAG = "AppVolumeInteractor"
    }
}
