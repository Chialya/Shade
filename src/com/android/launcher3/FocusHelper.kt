/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.launcher3

import android.util.Log
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderPagedView
import com.android.launcher3.util.FocusLogic

/**
 * A keyboard listener we set on all the workspace icons.
 */
internal class IconKeyEventListener : View.OnKeyListener {
    override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean =
        FocusHelper.handleIconKeyEvent(v, keyCode, event)
}

/**
 * A keyboard listener we set on all the hotseat buttons.
 */
internal class HotseatIconKeyEventListener : View.OnKeyListener {
    override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean =
        FocusHelper.handleHotseatButtonKeyEvent(v, keyCode, event)
}

/**
 * A keyboard listener we set on full screen pages (e.g. custom content).
 */
internal class FullscreenKeyEventListener : View.OnKeyListener {
    override fun onKey(v: View, keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
            keyCode == KeyEvent.KEYCODE_PAGE_DOWN || keyCode == KeyEvent.KEYCODE_PAGE_UP) {
            // Handle the key event just like a workspace icon would in these cases. In this case,
            // it will basically act as if there is a single icon in the top left (so you could
            // think of the fullscreen page as a focusable fullscreen widget).
            return FocusHelper.handleIconKeyEvent(v, keyCode, event)
        }
        return false
    }
}

/**
 * TODO: Reevaluate if this is still required
 */
object FocusHelper {

    private const val TAG = "FocusHelper"
    private const val DEBUG = false

    /**
     * Handles key events in paged folder.
     */
    class PagedFolderKeyEventListener(private val mFolder: Folder) : View.OnKeyListener {

        override fun onKey(v: View, keyCode: Int, e: KeyEvent): Boolean {
            val consume = FocusLogic.shouldConsume(keyCode)
            if (e.action == KeyEvent.ACTION_UP) {
                return consume
            }
            if (DEBUG) {
                Log.v(TAG, String.format("Handle ALL Folders keyevent=[%s].",
                    KeyEvent.keyCodeToString(keyCode)))
            }

            if (v.parent !is ShortcutAndWidgetContainer) {
                if (BaseFlags.IS_DOGFOOD_BUILD) {
                    throw IllegalStateException("Parent of the focused item is not supported.")
                } else {
                    return false
                }
            }

            // Initialize variables.
            val itemContainer = v.parent as ShortcutAndWidgetContainer
            val cellLayout = itemContainer.parent as CellLayout

            val iconIndex = itemContainer.indexOfChild(v)
            val pagedView = cellLayout.parent as FolderPagedView

            val pageIndex = pagedView.indexOfChild(cellLayout)
            val pageCount = pagedView.pageCount
            val isLayoutRtl = Utilities.isRtl(v.resources)

            val matrix = FocusLogic.createSparseMatrix(cellLayout)
            // Process focus.
            val newIconIndex = FocusLogic.handleKeyEvent(keyCode, matrix, iconIndex, pageIndex,
                pageCount, isLayoutRtl)
            if (newIconIndex == FocusLogic.NOOP) {
                handleNoopKey(keyCode, v)
                return consume
            }
            val newParent: ShortcutAndWidgetContainer?
            var child: View? = null

            when (newIconIndex) {
                FocusLogic.PREVIOUS_PAGE_RIGHT_COLUMN, FocusLogic.PREVIOUS_PAGE_LEFT_COLUMN -> {
                    newParent = getCellLayoutChildrenForIndex(pagedView, pageIndex - 1)
                    if (newParent != null) {
                        val row = (v.layoutParams as CellLayout.LayoutParams).cellY
                        pagedView.snapToPage(pageIndex - 1)
                        child = newParent.getChildAt(
                            if ((newIconIndex == FocusLogic.PREVIOUS_PAGE_LEFT_COLUMN) xor
                                newParent.invertLayoutHorizontally()) 0 else matrix.size - 1,
                            row)
                    }
                }
                FocusLogic.PREVIOUS_PAGE_FIRST_ITEM -> {
                    newParent = getCellLayoutChildrenForIndex(pagedView, pageIndex - 1)
                    if (newParent != null) {
                        pagedView.snapToPage(pageIndex - 1)
                        child = newParent.getChildAt(0, 0)
                    }
                }
                FocusLogic.PREVIOUS_PAGE_LAST_ITEM -> {
                    newParent = getCellLayoutChildrenForIndex(pagedView, pageIndex - 1)
                    if (newParent != null) {
                        pagedView.snapToPage(pageIndex - 1)
                        child = newParent.getChildAt(matrix.size - 1, matrix[0].size - 1)
                    }
                }
                FocusLogic.NEXT_PAGE_FIRST_ITEM -> {
                    newParent = getCellLayoutChildrenForIndex(pagedView, pageIndex + 1)
                    if (newParent != null) {
                        pagedView.snapToPage(pageIndex + 1)
                        child = newParent.getChildAt(0, 0)
                    }
                }
                FocusLogic.NEXT_PAGE_LEFT_COLUMN, FocusLogic.NEXT_PAGE_RIGHT_COLUMN -> {
                    newParent = getCellLayoutChildrenForIndex(pagedView, pageIndex + 1)
                    if (newParent != null) {
                        pagedView.snapToPage(pageIndex + 1)
                        child = FocusLogic.getAdjacentChildInNextFolderPage(
                            newParent, v, newIconIndex)
                    }
                }
                FocusLogic.CURRENT_PAGE_FIRST_ITEM -> child = cellLayout.getChildAt(0, 0)
                FocusLogic.CURRENT_PAGE_LAST_ITEM -> child = pagedView.lastItem
                else -> // Go to some item on the current page.
                    child = itemContainer.getChildAt(newIconIndex)
            }
            if (child != null) {
                child.requestFocus()
                playSoundEffect(keyCode, v)
            } else {
                handleNoopKey(keyCode, v)
            }
            return consume
        }

        fun handleNoopKey(keyCode: Int, v: View) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                mFolder.mFolderName.requestFocus()
                playSoundEffect(keyCode, v)
            }
        }
    }

    /**
     * Handles key events in the workspace hotseat (bottom of the screen).
     *
     * Currently we don't special case for the phone UI in different orientations, even though
     * the hotseat is on the side in landscape mode. This is to ensure that accessibility
     * consistency is maintained across rotations.
     */
    @JvmStatic
    fun handleHotseatButtonKeyEvent(v: View, keyCodeIn: Int, e: KeyEvent): Boolean {
        var keyCode = keyCodeIn
        val consume = FocusLogic.shouldConsume(keyCode)
        if (e.action == KeyEvent.ACTION_UP || !consume) {
            return consume
        }

        val launcher = Launcher.getLauncher(v.context)
        val profile = launcher.deviceProfile

        if (DEBUG) {
            Log.v(TAG, String.format(
                "Handle HOTSEAT BUTTONS keyevent=[%s] on hotseat buttons, isVertical=%s",
                KeyEvent.keyCodeToString(keyCode), profile.isVerticalBarLayout))
        }

        // Initialize the variables.
        val workspace = v.rootView.findViewById<View>(R.id.workspace) as Workspace
        val hotseatParent = v.parent as ShortcutAndWidgetContainer
        val hotseatLayout = hotseatParent.parent as CellLayout

        val pageIndex = workspace.nextPage
        val pageCount = workspace.childCount
        var iconIndex = hotseatParent.indexOfChild(v)

        val iconLayout = workspace.getChildAt(pageIndex) as CellLayout?
            ?: // This check is to guard against cases where key strokes rushes in when workspace
            // child creation/deletion is still in flux. (e.g., during drop or fling
            // animation.)
            return consume
        val iconParent: ViewGroup = iconLayout.shortcutsAndWidgets

        var parent: ViewGroup? = null
        var matrix: Array<IntArray>? = null

        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && !profile.isVerticalBarLayout) {
            matrix = FocusLogic.createSparseMatrixWithHotseat(iconLayout, hotseatLayout, profile)
            iconIndex += iconParent.childCount
            parent = iconParent
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && profile.isVerticalBarLayout) {
            matrix = FocusLogic.createSparseMatrixWithHotseat(iconLayout, hotseatLayout, profile)
            iconIndex += iconParent.childCount
            parent = iconParent
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && profile.isVerticalBarLayout) {
            keyCode = KeyEvent.KEYCODE_PAGE_DOWN
        } else {
            // For other KEYCODE_DPAD_LEFT and KEYCODE_DPAD_RIGHT navigation, do not use the
            // matrix extended with hotseat.
            matrix = FocusLogic.createSparseMatrix(hotseatLayout)
            parent = hotseatParent
        }

        // Process the focus.
        var newIconIndex = FocusLogic.handleKeyEvent(keyCode, matrix, iconIndex, pageIndex,
            pageCount, Utilities.isRtl(v.resources))

        var newIcon: View? = null
        when (newIconIndex) {
            FocusLogic.NEXT_PAGE_FIRST_ITEM -> {
                parent = getCellLayoutChildrenForIndex(workspace, pageIndex + 1)
                newIcon = parent.getChildAt(0)
                // TODO(hyunyoungs): handle cases where the child is not an icon but
                // a folder or a widget.
                workspace.snapToPage(pageIndex + 1)
            }
            FocusLogic.PREVIOUS_PAGE_FIRST_ITEM -> {
                parent = getCellLayoutChildrenForIndex(workspace, pageIndex - 1)
                newIcon = parent.getChildAt(0)
                // TODO(hyunyoungs): handle cases where the child is not an icon but
                // a folder or a widget.
                workspace.snapToPage(pageIndex - 1)
            }
            FocusLogic.PREVIOUS_PAGE_LAST_ITEM -> {
                parent = getCellLayoutChildrenForIndex(workspace, pageIndex - 1)
                newIcon = parent.getChildAt(parent.childCount - 1)
                // TODO(hyunyoungs): handle cases where the child is not an icon but
                // a folder or a widget.
                workspace.snapToPage(pageIndex - 1)
            }
            FocusLogic.PREVIOUS_PAGE_LEFT_COLUMN, FocusLogic.PREVIOUS_PAGE_RIGHT_COLUMN ->
                // Go to the previous page but keep the focus on the same hotseat icon.
                workspace.snapToPage(pageIndex - 1)
            FocusLogic.NEXT_PAGE_LEFT_COLUMN, FocusLogic.NEXT_PAGE_RIGHT_COLUMN ->
                // Go to the next page but keep the focus on the same hotseat icon.
                workspace.snapToPage(pageIndex + 1)
        }
        if (parent === iconParent && newIconIndex >= iconParent.childCount) {
            newIconIndex -= iconParent.childCount
        }
        if (parent != null) {
            if (newIcon == null && newIconIndex >= 0) {
                newIcon = parent.getChildAt(newIconIndex)
            }
            if (newIcon != null) {
                newIcon.requestFocus()
                playSoundEffect(keyCode, v)
            }
        }
        return consume
    }

    /**
     * Handles key events in a workspace containing icons.
     */
    @JvmStatic
    fun handleIconKeyEvent(v: View, keyCode: Int, e: KeyEvent): Boolean {
        val consume = FocusLogic.shouldConsume(keyCode)
        if (e.action == KeyEvent.ACTION_UP || !consume) {
            return consume
        }

        val launcher = Launcher.getLauncher(v.context)
        val profile = launcher.deviceProfile

        if (DEBUG) {
            Log.v(TAG, String.format("Handle WORKSPACE ICONS keyevent=[%s] isVerticalBar=%s",
                KeyEvent.keyCodeToString(keyCode), profile.isVerticalBarLayout))
        }

        // Initialize the variables.
        var parent: ShortcutAndWidgetContainer? = v.parent as ShortcutAndWidgetContainer
        var iconLayout = parent!!.parent as CellLayout
        val workspace = iconLayout.parent as Workspace
        val dragLayer = workspace.parent as ViewGroup
        val tabs = dragLayer.findViewById<ViewGroup>(R.id.drop_target_bar)
        val hotseat = dragLayer.findViewById<Hotseat>(R.id.hotseat)

        val iconIndex = parent.indexOfChild(v)
        val pageIndex = workspace.indexOfChild(iconLayout)
        val pageCount = workspace.childCount

        val hotseatLayout = hotseat.getChildAt(0) as CellLayout
        val hotseatParent = hotseatLayout.shortcutsAndWidgets
        var matrix: Array<IntArray>

        // KEYCODE_DPAD_DOWN in portrait (KEYCODE_DPAD_RIGHT in landscape) is the only key allowed
        // to take a user to the hotseat. For other dpad navigation, do not use the matrix extended
        // with the hotseat.
        matrix = if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !profile.isVerticalBarLayout) {
            FocusLogic.createSparseMatrixWithHotseat(iconLayout, hotseatLayout, profile)
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && profile.isVerticalBarLayout) {
            FocusLogic.createSparseMatrixWithHotseat(iconLayout, hotseatLayout, profile)
        } else {
            FocusLogic.createSparseMatrix(iconLayout)
        }

        // Process the focus.
        var newIconIndex = FocusLogic.handleKeyEvent(keyCode, matrix, iconIndex, pageIndex,
            pageCount, Utilities.isRtl(v.resources))
        val isRtl = Utilities.isRtl(v.resources)
        var newIcon: View? = null
        var workspaceLayout = workspace.getChildAt(pageIndex) as CellLayout
        when (newIconIndex) {
            FocusLogic.NOOP -> if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                newIcon = tabs
            }
            FocusLogic.PREVIOUS_PAGE_RIGHT_COLUMN, FocusLogic.NEXT_PAGE_RIGHT_COLUMN -> {
                var newPageIndex = pageIndex - 1
                if (newIconIndex == FocusLogic.NEXT_PAGE_RIGHT_COLUMN) {
                    newPageIndex = pageIndex + 1
                }
                val row = (v.layoutParams as CellLayout.LayoutParams).cellY
                parent = getCellLayoutChildrenForIndex(workspace, newPageIndex)
                if (parent != null) {
                    iconLayout = parent.parent as CellLayout
                    matrix = FocusLogic.createSparseMatrixWithPivotColumn(iconLayout,
                        iconLayout.countX, row)
                    newIconIndex = FocusLogic.handleKeyEvent(keyCode, matrix, FocusLogic.PIVOT,
                        newPageIndex, pageCount, Utilities.isRtl(v.resources))
                    newIcon = if (newIconIndex == FocusLogic.NEXT_PAGE_FIRST_ITEM) {
                        handleNextPageFirstItem(workspace, hotseatLayout, pageIndex, isRtl)
                    } else if (newIconIndex == FocusLogic.PREVIOUS_PAGE_LAST_ITEM) {
                        handlePreviousPageLastItem(workspace, hotseatLayout, pageIndex, isRtl)
                    } else {
                        parent.getChildAt(newIconIndex)
                    }
                }
            }
            FocusLogic.PREVIOUS_PAGE_FIRST_ITEM -> {
                workspaceLayout = workspace.getChildAt(pageIndex - 1) as CellLayout
                newIcon = getFirstFocusableIconInReadingOrder(workspaceLayout, isRtl)
                if (newIcon == null) {
                    // Check the hotseat if no focusable item was found on the workspace.
                    newIcon = getFirstFocusableIconInReadingOrder(hotseatLayout, isRtl)
                    workspace.snapToPage(pageIndex - 1)
                }
            }
            FocusLogic.PREVIOUS_PAGE_LAST_ITEM ->
                newIcon = handlePreviousPageLastItem(workspace, hotseatLayout, pageIndex, isRtl)
            FocusLogic.NEXT_PAGE_FIRST_ITEM ->
                newIcon = handleNextPageFirstItem(workspace, hotseatLayout, pageIndex, isRtl)
            FocusLogic.NEXT_PAGE_LEFT_COLUMN, FocusLogic.PREVIOUS_PAGE_LEFT_COLUMN -> {
                var newPageIndex = pageIndex + 1
                if (newIconIndex == FocusLogic.PREVIOUS_PAGE_LEFT_COLUMN) {
                    newPageIndex = pageIndex - 1
                }
                val row = (v.layoutParams as CellLayout.LayoutParams).cellY
                parent = getCellLayoutChildrenForIndex(workspace, newPageIndex)
                if (parent != null) {
                    iconLayout = parent.parent as CellLayout
                    matrix = FocusLogic.createSparseMatrixWithPivotColumn(iconLayout, -1, row)
                    newIconIndex = FocusLogic.handleKeyEvent(keyCode, matrix, FocusLogic.PIVOT,
                        newPageIndex, pageCount, Utilities.isRtl(v.resources))
                    newIcon = if (newIconIndex == FocusLogic.NEXT_PAGE_FIRST_ITEM) {
                        handleNextPageFirstItem(workspace, hotseatLayout, pageIndex, isRtl)
                    } else if (newIconIndex == FocusLogic.PREVIOUS_PAGE_LAST_ITEM) {
                        handlePreviousPageLastItem(workspace, hotseatLayout, pageIndex, isRtl)
                    } else {
                        parent.getChildAt(newIconIndex)
                    }
                }
            }
            FocusLogic.CURRENT_PAGE_FIRST_ITEM -> {
                newIcon = getFirstFocusableIconInReadingOrder(workspaceLayout, isRtl)
                if (newIcon == null) {
                    // Check the hotseat if no focusable item was found on the workspace.
                    newIcon = getFirstFocusableIconInReadingOrder(hotseatLayout, isRtl)
                }
            }
            FocusLogic.CURRENT_PAGE_LAST_ITEM -> {
                newIcon = getFirstFocusableIconInReverseReadingOrder(workspaceLayout, isRtl)
                if (newIcon == null) {
                    // Check the hotseat if no focusable item was found on the workspace.
                    newIcon = getFirstFocusableIconInReverseReadingOrder(hotseatLayout, isRtl)
                }
            }
            else -> {
                // current page, some item.
                val p = parent!!
                if (0 <= newIconIndex && newIconIndex < p.childCount) {
                    newIcon = p.getChildAt(newIconIndex)
                } else if (p.childCount <= newIconIndex &&
                    newIconIndex < p.childCount + hotseatParent.childCount) {
                    newIcon = hotseatParent.getChildAt(newIconIndex - p.childCount)
                }
            }
        }
        if (newIcon != null) {
            newIcon.requestFocus()
            playSoundEffect(keyCode, v)
        }
        return consume
    }

    //
    // Helper methods.
    //

    /**
     * Private helper method to get the CellLayoutChildren given a CellLayout index.
     */
    @JvmStatic
    fun getCellLayoutChildrenForIndex(container: ViewGroup, i: Int): ShortcutAndWidgetContainer {
        val parent = container.getChildAt(i) as CellLayout
        return parent.shortcutsAndWidgets
    }

    /**
     * Helper method to be used for playing sound effects.
     */
    @JvmStatic
    fun playSoundEffect(keyCode: Int, v: View) {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> v.playSoundEffect(SoundEffectConstants.NAVIGATION_LEFT)
            KeyEvent.KEYCODE_DPAD_RIGHT -> v.playSoundEffect(SoundEffectConstants.NAVIGATION_RIGHT)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MOVE_END ->
                v.playSoundEffect(SoundEffectConstants.NAVIGATION_DOWN)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MOVE_HOME ->
                v.playSoundEffect(SoundEffectConstants.NAVIGATION_UP)
            else -> {}
        }
    }

    private fun handlePreviousPageLastItem(
        workspace: Workspace, hotseatLayout: CellLayout, pageIndex: Int, isRtl: Boolean
    ): View? {
        if (pageIndex - 1 < 0) {
            return null
        }
        val workspaceLayout = workspace.getChildAt(pageIndex - 1) as CellLayout
        var newIcon = getFirstFocusableIconInReverseReadingOrder(workspaceLayout, isRtl)
        if (newIcon == null) {
            // Check the hotseat if no focusable item was found on the workspace.
            newIcon = getFirstFocusableIconInReverseReadingOrder(hotseatLayout, isRtl)
            workspace.snapToPage(pageIndex - 1)
        }
        return newIcon
    }

    private fun handleNextPageFirstItem(
        workspace: Workspace, hotseatLayout: CellLayout, pageIndex: Int, isRtl: Boolean
    ): View? {
        if (pageIndex + 1 >= workspace.pageCount) {
            return null
        }
        val workspaceLayout = workspace.getChildAt(pageIndex + 1) as CellLayout
        var newIcon = getFirstFocusableIconInReadingOrder(workspaceLayout, isRtl)
        if (newIcon == null) {
            // Check the hotseat if no focusable item was found on the workspace.
            newIcon = getFirstFocusableIconInReadingOrder(hotseatLayout, isRtl)
            workspace.snapToPage(pageIndex + 1)
        }
        return newIcon
    }

    private fun getFirstFocusableIconInReadingOrder(cellLayout: CellLayout, isRtl: Boolean): View? {
        val countX = cellLayout.countX
        for (y in 0 until cellLayout.countY) {
            val increment = if (isRtl) -1 else 1
            var x = if (isRtl) countX - 1 else 0
            while (0 <= x && x < countX) {
                val icon = cellLayout.getChildAt(x, y)
                if (icon != null && icon.isFocusable) {
                    return icon
                }
                x += increment
            }
        }
        return null
    }

    private fun getFirstFocusableIconInReverseReadingOrder(
        cellLayout: CellLayout, isRtl: Boolean
    ): View? {
        val countX = cellLayout.countX
        for (y in cellLayout.countY - 1 downTo 0) {
            val increment = if (isRtl) 1 else -1
            var x = if (isRtl) 0 else countX - 1
            while (0 <= x && x < countX) {
                val icon = cellLayout.getChildAt(x, y)
                if (icon != null && icon.isFocusable) {
                    return icon
                }
                x += increment
            }
        }
        return null
    }
}
