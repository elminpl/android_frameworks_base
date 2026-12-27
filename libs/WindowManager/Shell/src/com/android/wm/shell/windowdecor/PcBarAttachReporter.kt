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

package com.android.wm.shell.windowdecor

import android.app.ActivityManager.RunningTaskInfo
import android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD
import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.content.Context
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import android.view.Display
import com.android.wm.shell.ShellTaskOrganizer
import com.android.wm.shell.common.DisplayController
import com.android.wm.shell.desktopmode.DesktopWallpaperActivity
import com.android.wm.shell.desktopmode.isTaskMaximized

/**
 * Tells the PC's bars when the focused window is maximized: while the focused freeform window of a
 * display is maximized, that is its bounds fill the display's stable bounds
 * (DesktopModeUtils.isTaskMaximized, the same test the window's maximize button uses). It writes
 * Settings.System pc_bar_attached, one key per display (SystemUI's PcBarSettings.attachedKey,
 * Launcher3's PcBar.attachedKey), which the taskbar and the status window follow. It reports while
 * an option needs it (Settings.Secure): the floating bar on the edge (pc_bar_attach_maximized), or
 * the bars opaque (pc_bar_opaque_maximized).
 *
 * While the bars auto hide only for a window that fills the screen (Settings.Secure
 * pc_autohide_maximized_only), it also writes Settings.System pc_window_fills_screen, one key per
 * display (SystemUI's PcBarSettings.windowFillsScreenKey, Launcher3's PcBar.windowFillsScreenKey):
 * 1 while any window seen on the display is maximized or covers all of it, focused or not, since
 * the bars cover it either way. Main thread only ([mainHandler]'s).
 */
class PcBarAttachReporter(
    private val context: Context,
    private val displayController: DisplayController,
    private val taskOrganizer: ShellTaskOrganizer,
    mainHandler: Handler,
) {
    // The task that made each display attached, so only its own changes can end it.
    private val attachedBy = HashMap<Int, Int>()

    private var isEnabled: Boolean = readEnabled()

    // The display that each visible window filling one is on. Followed with the option off too, so
    // the windows already open count when it is turned on.
    private val filledDisplayByTask = HashMap<Int, Int>()

    private var reportsFilled: Boolean = readReportsFilled()

    init {
        // Settings.System outlives this process, a reboot and a user switch: a stored 1 would
        // keep the bar on the edge with no maximized window. Every display starts floating.
        if (isEnabled) clearAll()
        if (reportsFilled) reportFilledOnAll()
        // The opaque bars are turned on and off without a restart of this process (the edge
        // changes the window's insets, and SystemUI restarts for it).
        val observer =
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) = onSettingChanged()
            }
        (SETTINGS + FILLS_SETTING).forEach {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(it),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
    }

    private fun readEnabled(): Boolean = SETTINGS.any(::readSetting)

    private fun readReportsFilled(): Boolean = readSetting(FILLS_SETTING)

    private fun readSetting(name: String): Boolean =
        Settings.Secure.getIntForUser(context.contentResolver, name, 0, UserHandle.USER_CURRENT) != 0

    /** An option changed: the reports start or stop, from a state where no display is attached. */
    private fun onSettingChanged() {
        val nowReportsFilled = readReportsFilled()
        if (nowReportsFilled != reportsFilled) {
            reportsFilled = nowReportsFilled
            // Turned off, no display is left filled.
            reportFilledOnAll()
        }
        val isNowEnabled = readEnabled()
        if (isNowEnabled == isEnabled) return
        isEnabled = isNowEnabled
        attachedBy.clear()
        clearAll()
    }

    /** Another user has their own options, and their stored reports are from their last session. */
    fun onUserChanged() {
        reportsFilled = readReportsFilled()
        if (reportsFilled) reportFilledOnAll()
    }

    private fun clearAll() = forEachDisplay(::clear)

    private fun reportFilledOnAll() = forEachDisplay(::reportFilled)

    private fun forEachDisplay(action: (Int) -> Unit) =
        context.getSystemService(DisplayManager::class.java).displays.forEach { action(it.displayId) }

    /** [taskInfo] changed, [isFocused] being whether it is the focused task of its display. */
    fun onTaskChanged(taskInfo: RunningTaskInfo, isFocused: Boolean) {
        if (!isEnabled) return
        val displayId = taskInfo.displayId
        val isMaximized =
            isFocused &&
                taskInfo.windowingMode == WINDOWING_MODE_FREEFORM &&
                displayController.getDisplayLayout(displayId)?.let { isTaskMaximized(taskInfo, it) } == true
        when {
            isMaximized && attachedBy[displayId] == taskInfo.taskId -> Unit
            isMaximized -> report(displayId, taskInfo.taskId)
            isFocused && attachedBy.containsKey(displayId) -> report(displayId, null)
            attachedBy[displayId] == taskInfo.taskId -> report(displayId, null)
        }
    }

    /** [taskInfo] closed, or left the desktop. */
    fun onTaskGone(taskInfo: RunningTaskInfo) {
        if (attachedBy[taskInfo.displayId] == taskInfo.taskId) report(taskInfo.displayId, null)
    }

    /**
     * The task opened, closed, moved, or was shown or hidden (minimized, or its desk left). Also for
     * a task without a window decoration, as a fullscreen one. The organizer has its state as of
     * now: a transition can bring an older one.
     */
    fun updateFilled(taskId: Int) {
        val displayId =
            taskOrganizer.getRunningTaskInfo(taskId)?.takeIf(::isFillingDisplay)?.displayId
        val previous =
            if (displayId == null) filledDisplayByTask.remove(taskId)
            else filledDisplayByTask.put(taskId, displayId)
        if (previous == displayId || !reportsFilled) return
        previous?.let(::reportFilled)
        displayId?.let(::reportFilled)
    }

    /**
     * Whether an app's window is seen that is maximized, or covers the whole display: full
     * immersive or fullscreen.
     */
    private fun isFillingDisplay(taskInfo: RunningTaskInfo): Boolean {
        if (!taskInfo.isVisible || taskInfo.activityType != ACTIVITY_TYPE_STANDARD) return false
        // The desktop's own background.
        if (DesktopWallpaperActivity.isWallpaperTask(taskInfo)) return false
        val layout = displayController.getDisplayLayout(taskInfo.displayId) ?: return false
        val bounds = taskInfo.configuration.windowConfiguration.bounds
        return (bounds.width() >= layout.width() && bounds.height() >= layout.height()) ||
            (taskInfo.windowingMode == WINDOWING_MODE_FREEFORM && isTaskMaximized(taskInfo, layout))
    }

    private fun reportFilled(displayId: Int) {
        val isFilled = reportsFilled && filledDisplayByTask.containsValue(displayId)
        Settings.System.putIntForUser(
            context.contentResolver,
            keyOfDisplay(FILLS_SCREEN, displayId),
            if (isFilled) 1 else 0,
            UserHandle.USER_CURRENT,
        )
    }

    private fun clear(displayId: Int) {
        Settings.System.putIntForUser(
            context.contentResolver,
            attachedKey(displayId),
            0,
            UserHandle.USER_CURRENT,
        )
    }

    private fun report(displayId: Int, taskId: Int?) {
        if (taskId == null) attachedBy.remove(displayId) else attachedBy[displayId] = taskId
        Settings.System.putIntForUser(
            context.contentResolver,
            attachedKey(displayId),
            if (taskId == null) 0 else 1,
            UserHandle.USER_CURRENT,
        )
    }

    private fun attachedKey(displayId: Int) = keyOfDisplay(ATTACHED, displayId)

    private fun keyOfDisplay(name: String, displayId: Int) =
        if (displayId == Display.DEFAULT_DISPLAY) name else "${name}_$displayId"

    private companion object {
        /** SystemUI's PcBarSettings.ATTACH_MAXIMIZED and OPAQUE_MAXIMIZED. */
        val SETTINGS = listOf("pc_bar_attach_maximized", "pc_bar_opaque_maximized")
        const val ATTACHED = "pc_bar_attached"

        /** SystemUI's PcBarSettings.AUTO_HIDE_MAXIMIZED_ONLY and WINDOW_FILLS_SCREEN. */
        const val FILLS_SETTING = "pc_autohide_maximized_only"
        const val FILLS_SCREEN = "pc_window_fills_screen"
    }
}
