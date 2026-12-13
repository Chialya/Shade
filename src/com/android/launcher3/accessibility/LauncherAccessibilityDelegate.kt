package com.android.launcher3.accessibility

import android.app.AlertDialog
import android.appwidget.AppWidgetProviderInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.SparseArray
import android.view.View
import android.view.View.AccessibilityDelegate
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import com.android.launcher3.AppInfo
import com.android.launcher3.AppWidgetResizeFrame
import com.android.launcher3.BubbleTextView
import com.android.launcher3.CellLayout
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.PendingAddItemInfo
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.dragndrop.DragController.DragListener
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.folder.Folder
import com.android.launcher3.keyboard.CustomActionsPopup
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.popup.PopupContainerWithArrow
import com.android.launcher3.touch.ItemLongClickListener
import com.android.launcher3.util.IntArray as LauncherIntArray
import com.android.launcher3.util.ShortcutUtil
import com.android.launcher3.widget.LauncherAppWidgetHostView

open class LauncherAccessibilityDelegate(
    @JvmField protected val mLauncher: Launcher
) : AccessibilityDelegate(), DragListener {

    enum class DragType {
        ICON,
        FOLDER,
        WIDGET
    }

    class DragInfo {
        @JvmField var dragType: DragType? = null
        @JvmField var info: ItemInfo? = null
        @JvmField var item: View? = null
    }

    @JvmField
    protected val mActions = SparseArray<AccessibilityAction>()

    var dragInfo: DragInfo? = null
        private set

    init {
        mActions.put(REMOVE, AccessibilityAction(REMOVE,
            mLauncher.getText(R.string.remove_drop_target_label)))
        mActions.put(UNINSTALL, AccessibilityAction(UNINSTALL,
            mLauncher.getText(R.string.uninstall_drop_target_label)))
        mActions.put(RECONFIGURE, AccessibilityAction(RECONFIGURE,
            mLauncher.getText(R.string.gadget_setup_text)))
        mActions.put(ADD_TO_WORKSPACE, AccessibilityAction(ADD_TO_WORKSPACE,
            mLauncher.getText(R.string.action_add_to_workspace)))
        mActions.put(MOVE, AccessibilityAction(MOVE,
            mLauncher.getText(R.string.action_move)))
        mActions.put(MOVE_TO_WORKSPACE, AccessibilityAction(MOVE_TO_WORKSPACE,
            mLauncher.getText(R.string.action_move_to_workspace)))
        mActions.put(RESIZE, AccessibilityAction(RESIZE,
            mLauncher.getText(R.string.action_resize)))
        mActions.put(DEEP_SHORTCUTS, AccessibilityAction(DEEP_SHORTCUTS,
            mLauncher.getText(R.string.action_deep_shortcut)))
        mActions.put(SHORTCUTS_AND_NOTIFICATIONS, AccessibilityAction(DEEP_SHORTCUTS,
            mLauncher.getText(R.string.shortcuts_menu_with_notifications_description)))
    }

    fun addAccessibilityAction(action: Int, actionLabel: Int) {
        mActions.put(action, AccessibilityAction(action, mLauncher.getText(actionLabel)))
    }

    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        addSupportedActions(host, info, false)
    }

    open fun addSupportedActions(host: View, info: AccessibilityNodeInfo, fromKeyboard: Boolean) {
        val item = host.tag as? ItemInfo ?: return

        // If the request came from keyboard, do not add custom shortcuts as that is already
        // exposed as a direct shortcut
        if (!fromKeyboard && ShortcutUtil.supportsShortcuts(item)) {
            info.addAction(mActions.get(if (NotificationListener.getInstanceIfConnected() != null)
                SHORTCUTS_AND_NOTIFICATIONS else DEEP_SHORTCUTS))
        }

        for (target in mLauncher.dropTargetBar.dropTargets) {
            if (target.supportsAccessibilityDrop(item, host)) {
                info.addAction(mActions.get(target.getAccessibilityAction()))
            }
        }

        // Do not add move actions for keyboard request as this uses virtual nodes.
        if (!fromKeyboard && itemSupportsAccessibleDrag(item)) {
            info.addAction(mActions.get(MOVE))

            if (item.container >= 0) {
                info.addAction(mActions.get(MOVE_TO_WORKSPACE))
            } else if (item is LauncherAppWidgetInfo) {
                if (!getSupportedResizeActions(host, item).isEmpty()) {
                    info.addAction(mActions.get(RESIZE))
                }
            }
        }

        if (item is AppInfo || item is PendingAddItemInfo) {
            info.addAction(mActions.get(ADD_TO_WORKSPACE))
        }
    }

    private fun itemSupportsAccessibleDrag(item: ItemInfo): Boolean {
        if (item is WorkspaceItemInfo) {
            // Support the action unless the item is in a context menu.
            return item.screenId >= 0
        }
        return item is LauncherAppWidgetInfo || item is FolderInfo
    }

    override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
        val tag = host.tag
        if (tag is ItemInfo && performAction(host, tag, action)) {
            return true
        }
        return super.performAccessibilityAction(host, action, args)
    }

    open fun performAction(host: View, item: ItemInfo, action: Int): Boolean {
        if (action == ACTION_LONG_CLICK && ShortcutUtil.isDeepShortcut(item)) {
            val popup = CustomActionsPopup(mLauncher, host)
            if (popup.canShow()) {
                popup.show()
                return true
            }
        }
        if (action == MOVE) {
            beginAccessibleDrag(host, item)
        } else if (action == ADD_TO_WORKSPACE) {
            val coordinates = IntArray(2)
            val screenId = findSpaceOnWorkspace(item, coordinates)
            mLauncher.stateManager.goToState(NORMAL, true) {
                if (item is AppInfo) {
                    val info = item.makeWorkspaceItem()
                    mLauncher.modelWriter.addItemToDatabase(info,
                        Favorites.CONTAINER_DESKTOP,
                        screenId, coordinates[0], coordinates[1])

                    val itemList = ArrayList<ItemInfo>()
                    itemList.add(info)
                    mLauncher.bindItems(itemList, true)
                } else if (item is PendingAddItemInfo) {
                    val workspace = mLauncher.workspace
                    workspace.snapToPage(workspace.getPageIndexForScreenId(screenId))
                    mLauncher.addPendingItem(item, Favorites.CONTAINER_DESKTOP,
                        screenId, coordinates, item.spanX, item.spanY)
                }
                announceConfirmation(R.string.item_added_to_workspace)
            }
            return true
        } else if (action == MOVE_TO_WORKSPACE) {
            val folder = Folder.getOpen(mLauncher)!!
            folder.close(true)
            val info = item as WorkspaceItemInfo
            folder.info.remove(info, false)

            val coordinates = IntArray(2)
            val screenId = findSpaceOnWorkspace(item, coordinates)
            mLauncher.modelWriter.moveItemInDatabase(info,
                Favorites.CONTAINER_DESKTOP,
                screenId, coordinates[0], coordinates[1])

            // Bind the item in next frame so that if a new workspace page was created,
            // it will get laid out.
            Handler(Looper.getMainLooper()).post {
                val itemList = ArrayList<ItemInfo>()
                itemList.add(item)
                mLauncher.bindItems(itemList, true)
                announceConfirmation(R.string.item_moved)
            }
        } else if (action == RESIZE) {
            val info = item as LauncherAppWidgetInfo
            val actions = getSupportedResizeActions(host, info)
            val labels = arrayOfNulls<CharSequence>(actions.size())
            for (i in 0 until actions.size()) {
                labels[i] = mLauncher.getText(actions.get(i))
            }

            AlertDialog.Builder(mLauncher)
                .setTitle(R.string.action_resize)
                .setItems(labels) { dialog, which ->
                    performResizeAction(actions.get(which), host, info)
                    dialog.dismiss()
                }
                .show()
            return true
        } else if (action == DEEP_SHORTCUTS) {
            return PopupContainerWithArrow.showForIcon(host as BubbleTextView) != null
        } else {
            for (dropTarget in mLauncher.dropTargetBar.dropTargets) {
                if (dropTarget.supportsAccessibilityDrop(item, host) &&
                    action == dropTarget.getAccessibilityAction()) {
                    dropTarget.onAccessibilityDrop(host, item)
                    return true
                }
            }
        }
        return false
    }

    private fun getSupportedResizeActions(host: View, info: LauncherAppWidgetInfo): LauncherIntArray {
        val actions = LauncherIntArray()

        val providerInfo = (host as LauncherAppWidgetHostView).appWidgetInfo ?: return actions

        val layout = host.getParent().parent as CellLayout
        if ((providerInfo.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0) {
            if (layout.isRegionVacant(info.cellX + info.spanX, info.cellY, 1, info.spanY) ||
                layout.isRegionVacant(info.cellX - 1, info.cellY, 1, info.spanY)) {
                actions.add(R.string.action_increase_width)
            }

            if (info.spanX > info.minSpanX && info.spanX > 1) {
                actions.add(R.string.action_decrease_width)
            }
        }

        if ((providerInfo.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0) {
            if (layout.isRegionVacant(info.cellX, info.cellY + info.spanY, info.spanX, 1) ||
                layout.isRegionVacant(info.cellX, info.cellY - 1, info.spanX, 1)) {
                actions.add(R.string.action_increase_height)
            }

            if (info.spanY > info.minSpanY && info.spanY > 1) {
                actions.add(R.string.action_decrease_height)
            }
        }
        return actions
    }

    internal fun performResizeAction(action: Int, host: View, info: LauncherAppWidgetInfo) {
        val lp = host.layoutParams as CellLayout.LayoutParams
        val layout = host.parent.parent as CellLayout
        layout.markCellsAsUnoccupiedForView(host)

        if (action == R.string.action_increase_width) {
            if (((host.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                    && layout.isRegionVacant(info.cellX - 1, info.cellY, 1, info.spanY))
                || !layout.isRegionVacant(info.cellX + info.spanX, info.cellY, 1, info.spanY)) {
                lp.cellX--
                info.cellX--
            }
            lp.cellHSpan++
            info.spanX++
        } else if (action == R.string.action_decrease_width) {
            lp.cellHSpan--
            info.spanX--
        } else if (action == R.string.action_increase_height) {
            if (!layout.isRegionVacant(info.cellX, info.cellY + info.spanY, info.spanX, 1)) {
                lp.cellY--
                info.cellY--
            }
            lp.cellVSpan++
            info.spanY++
        } else if (action == R.string.action_decrease_height) {
            lp.cellVSpan--
            info.spanY--
        }

        layout.markCellsAsOccupiedForView(host)
        (host as LauncherAppWidgetHostView).updateAppWidgetSize(Bundle(),
            AppWidgetResizeFrame.getWidgetSizes(mLauncher, info.spanX, info.spanY))
        host.requestLayout()
        mLauncher.modelWriter.updateItemInDatabase(info)
        announceConfirmation(mLauncher.getString(R.string.widget_resized, info.spanX, info.spanY))
    }

    protected fun announceConfirmation(resId: Int) {
        announceConfirmation(mLauncher.resources.getString(resId))
    }

    protected fun announceConfirmation(confirmation: String?) {
        AccessibilityManagerCompat.announce(mLauncher.dragLayer, confirmation)
    }

    fun isInAccessibleDrag(): Boolean = dragInfo != null

    /**
     * @param clickedTarget the actual view that was clicked
     * @param dropLocation relative to `clickedTarget`. If provided, its center is used
     * as the actual drop location otherwise the views center is used.
     */
    fun handleAccessibleDrop(clickedTarget: View, dropLocation: Rect?, confirmation: String?) {
        if (!isInAccessibleDrag()) return

        val loc = IntArray(2)
        if (dropLocation == null) {
            loc[0] = clickedTarget.width / 2
            loc[1] = clickedTarget.height / 2
        } else {
            loc[0] = dropLocation.centerX()
            loc[1] = dropLocation.centerY()
        }

        mLauncher.dragLayer.getDescendantCoordRelativeToSelf(clickedTarget, loc)
        mLauncher.dragController.completeAccessibleDrag(loc)

        if (!TextUtils.isEmpty(confirmation)) {
            announceConfirmation(confirmation)
        }
    }

    fun beginAccessibleDrag(item: View, info: ItemInfo) {
        val dragInfo = DragInfo()
        dragInfo.info = info
        dragInfo.item = item
        dragInfo.dragType = DragType.ICON
        if (info is FolderInfo) {
            dragInfo.dragType = DragType.FOLDER
        } else if (info is LauncherAppWidgetInfo) {
            dragInfo.dragType = DragType.WIDGET
        }
        this.dragInfo = dragInfo

        val pos = Rect()
        mLauncher.dragLayer.getDescendantRectRelativeToSelf(item, pos)
        mLauncher.dragController.prepareAccessibleDrag(pos.centerX(), pos.centerY())
        mLauncher.dragController.addDragListener(this)

        val options = DragOptions()
        options.isAccessibleDrag = true
        ItemLongClickListener.beginDrag(item, mLauncher, info, options)
    }

    override fun onDragStart(dragObject: DragObject, options: DragOptions) {
        // No-op
    }

    override fun onDragEnd() {
        mLauncher.dragController.removeDragListener(this)
        dragInfo = null
    }

    /**
     * Find empty space on the workspace and returns the screenId.
     */
    protected fun findSpaceOnWorkspace(info: ItemInfo, outCoordinates: IntArray): Int {
        val workspace = mLauncher.workspace
        val workspaceScreens = workspace.screenOrder
        var screenId: Int

        // First check if there is space on the current screen.
        var screenIndex = workspace.currentPage
        screenId = workspaceScreens.get(screenIndex)
        var layout = workspace.getPageAt(screenIndex) as CellLayout

        var found = layout.findCellForSpan(outCoordinates, info.spanX, info.spanY)
        screenIndex = 0
        while (!found && screenIndex < workspaceScreens.size()) {
            screenId = workspaceScreens.get(screenIndex)
            layout = workspace.getPageAt(screenIndex) as CellLayout
            found = layout.findCellForSpan(outCoordinates, info.spanX, info.spanY)
            screenIndex++
        }

        if (found) {
            return screenId
        }

        workspace.addExtraEmptyScreen()
        screenId = workspace.commitExtraEmptyScreen()
        layout = workspace.getScreenWithId(screenId)!!
        found = layout.findCellForSpan(outCoordinates, info.spanX, info.spanY)

        if (!found) {
            Log.wtf(TAG, "Not enough space on an empty screen")
        }
        return screenId
    }

    companion object {
        private const val TAG = "LauncherAccessibilityDelegate"

        @JvmField val REMOVE = R.id.action_remove
        @JvmField val UNINSTALL = R.id.action_uninstall
        @JvmField val RECONFIGURE = R.id.action_reconfigure
        @JvmField val ADD_TO_WORKSPACE = R.id.action_add_to_workspace
        @JvmField val MOVE = R.id.action_move
        @JvmField val MOVE_TO_WORKSPACE = R.id.action_move_to_workspace
        @JvmField val RESIZE = R.id.action_resize
        @JvmField val DEEP_SHORTCUTS = R.id.action_deep_shortcuts
        @JvmField val SHORTCUTS_AND_NOTIFICATIONS = R.id.action_shortcuts_and_notifications
    }
}
