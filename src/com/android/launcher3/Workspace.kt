/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.LayoutTransition
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.IBinder
import android.os.Message
import android.os.Parcelable
import android.os.UserHandle
import android.text.TextUtils
import android.util.AttributeSet
import android.util.Log
import android.util.SparseArray
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.android.launcher3.LauncherAnimUtils.OVERVIEW_TRANSITION_MS
import com.android.launcher3.LauncherAnimUtils.SPRING_LOADED_EXIT_DELAY
import com.android.launcher3.LauncherAnimUtils.SPRING_LOADED_TRANSITION_MS
import com.android.launcher3.Launcher.LauncherOverlay
import com.android.launcher3.LauncherAppWidgetHost.ProviderChangedListener
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.SPRING_LOADED
import com.android.launcher3.LauncherStateManager.AnimationConfig
import com.android.launcher3.accessibility.AccessibleDragListenerAdapter
import com.android.launcher3.accessibility.WorkspaceAccessibilityHelper
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.BaseFlags.Companion.ADAPTIVE_ICON_WINDOW_ANIM
import com.android.launcher3.dot.FolderDotInfo
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.DragLayer.Companion.ALPHA_INDEX_OVERLAY
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.dragndrop.SpringLoadedDragController
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.folder.PreviewBackground
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.graphics.PreloadIconDrawable
import com.android.launcher3.graphics.RotationMode
import com.android.launcher3.pageindicators.WorkspacePageIndicator
import com.android.launcher3.popup.PopupContainerWithArrow
import com.android.launcher3.shortcuts.ShortcutDragPreviewProvider
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.touch.WorkspaceTouchListener
import com.android.launcher3.util.Executors
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSparseArrayMap
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.WallpaperOffsetInterpolator
import com.android.launcher3.widget.LauncherAppWidgetHostView
import com.android.launcher3.widget.PendingAddShortcutInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.PendingAppWidgetHostView
import java.util.ArrayList
import java.util.HashSet
import java.util.function.Predicate

/**
 * The workspace is a wide area with a wallpaper and a finite number of pages.
 * Each page contains a number of icons, folders or widgets the user can
 * interact with. A workspace is meant to be used with a fixed width only.
 */
open class Workspace @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyle: Int = 0
) : PagedView<WorkspacePageIndicator>(context, attrs, defStyle),
    DropTarget, DragSource, View.OnTouchListener,
    DragController.DragListener, Insettable, LauncherStateManager.StateHandler,
    WorkspaceLayoutManager {

    private var mLayoutTransition: LayoutTransition? = null
    internal val mWallpaperManager: WallpaperManager

    private var mDragSourceInternal: ShortcutAndWidgetContainer? = null

    internal val mWorkspaceScreens = IntSparseArrayMap<CellLayout>()
    internal val mScreenOrder = IntArray()

    internal var mRemoveEmptyScreenRunnable: Runnable? = null
    internal var mDeferRemoveExtraEmptyScreen = false

    /**
     * CellInfo for the cell that is currently being dragged
     */
    private var mDragInfo: CellLayout.CellInfo? = null

    /**
     * Target drop area calculated during last acceptDrop call.
     */
    internal var mTargetCell: kotlin.IntArray = kotlin.IntArray(2)
    private var mDragOverX = -1
    private var mDragOverY = -1

    /**
     * The CellLayout that is currently being dragged over
     */
    internal var mDragTargetLayout: CellLayout? = null

    /**
     * The CellLayout that we will show as highlighted
     */
    private var mDragOverlappingLayout: CellLayout? = null

    /**
     * The CellLayout which will be dropped to
     */
    private var mDropToLayout: CellLayout? = null

    internal val mLauncher: Launcher
    internal var mDragController: DragController? = null

    private val mTempRect = Rect()
    private val mTempXY = kotlin.IntArray(2)
    private val mTempFXY = FloatArray(2)
    internal var mDragViewVisualCenter = FloatArray(2)
    private val mTempTouchCoordinates = FloatArray(2)

    private var mSpringLoadedDragController: SpringLoadedDragController? = null

    private var mIsSwitchingState = false

    internal var mChildrenLayersEnabled = true

    private var mStripScreensOnPageStopMoving = false

    private var mOutlineProvider: DragPreviewProvider? = null
    private var mWorkspaceFadeInAdjacentScreens = false

    internal val mWallpaperOffset: WallpaperOffsetInterpolator

    private var mUnlockWallpaperFromDefaultPageOnLayout = false

    private val mFolderCreationAlarm = Alarm()
    private val mReorderAlarm = Alarm()
    private var mFolderCreateBg: PreviewBackground? = null
    private var mDragOverFolderIcon: FolderIcon? = null
    private var mCreateUserFolderOnDrop = false
    private var mAddToExistingFolderOnDrop = false
    private var mMaxDistanceForFolderCreation = 0f

    // Variables relating to touch disambiguation (scrolling workspace vs. scrolling a widget)
    private var mXDown = 0f
    private var mYDown = 0f

    private var mDragMode = DRAG_MODE_NONE
    internal var mLastReorderX = -1
    internal var mLastReorderY = -1

    private var mSavedStates: SparseArray<Parcelable>? = null
    private val mRestoredPages = IntArray()

    private var mCurrentScale = 0f
    private var mTransitionProgress = 0f

    // State related to Launcher Overlay
    internal var mLauncherOverlay: LauncherOverlay? = null
    internal var mScrollInteractionBegan = false
    internal var mStartedSendingScrollEvents = false
    internal var mLastOverlayScroll = 0f
    internal var mOverlayShown = false
    private var mOnOverlayHiddenCallback: Runnable? = null

    private var mForceDrawAdjacentPages = false
    // Total over scrollX in the overlay direction.
    private var mOverlayTranslation = 0f

    // Handles workspace state transitions
    private val mStateTransitionAnimation: WorkspaceStateTransitionAnimation

    init {
        mLauncher = Launcher.getLauncher(context)
        mStateTransitionAnimation = WorkspaceStateTransitionAnimation(mLauncher, this)
        mWallpaperManager = WallpaperManager.getInstance(context)

        mWallpaperOffset = WallpaperOffsetInterpolator(this)

        isHapticFeedbackEnabled = false
        initWorkspace()

        // Disable multitouch across the workspace/all apps/customize tray
        isMotionEventSplittingEnabled = true
        setOnTouchListener(WorkspaceTouchListener(mLauncher, this))
    }

    override fun setInsets(insets: Rect) {
        val grid = mLauncher.deviceProfile
        val stableGrid = mLauncher.wallpaperDeviceProfile

        mMaxDistanceForFolderCreation = if (stableGrid.isTablet) {
            0.75f * stableGrid.iconSizePx
        } else {
            0.55f * stableGrid.iconSizePx
        }
        mWorkspaceFadeInAdjacentScreens = grid.shouldFadeAdjacentWorkspaceScreens()

        val padding = stableGrid.workspacePadding
        val rotationMode = mLauncher.rotationMode

        rotationMode.mapRect(padding, mTempRect)
        setPadding(mTempRect.left, mTempRect.top, mTempRect.right, mTempRect.bottom)
        rotationMode.mapRect(stableGrid.insets, mInsets)

        if (mWorkspaceFadeInAdjacentScreens) {
            // In landscape mode the page spacing is set to the default.
            pageSpacing = grid.edgeMarginPx
        } else {
            // In portrait, we want the pages spaced such that there is no
            // overhang of the previous / next page into the current page viewport.
            // We assume symmetrical padding in portrait mode.
            pageSpacing = Math.max(grid.edgeMarginPx, padding.left + 1)
        }

        val paddingLeftRight = stableGrid.cellLayoutPaddingLeftRightPx
        val paddingBottom = stableGrid.cellLayoutBottomPaddingPx
        for (i in mWorkspaceScreens.size() - 1 downTo 0) {
            val page = mWorkspaceScreens.valueAt(i)
            page.setRotationMode(rotationMode)
            page.setPadding(paddingLeftRight, 0, paddingLeftRight, paddingBottom)
        }
    }

    /**
     * Estimates the size of an item using spans: hSpan, vSpan.
     *
     * @return MAX_VALUE for each dimension if unsuccessful.
     */
    fun estimateItemSize(itemInfo: ItemInfo): kotlin.IntArray {
        val size = kotlin.IntArray(2)
        if (childCount > 0) {
            // Use the first page to estimate the child position
            val cl = getChildAt(0) as CellLayout

            val isWidget = itemInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET

            val r = estimateItemPosition(cl, 0, 0, itemInfo.spanX, itemInfo.spanY)

            var scale = 1f
            if (isWidget) {
                val profile = mLauncher.wallpaperDeviceProfile
                scale = Utilities.shrinkRect(r, profile.appWidgetScale.x, profile.appWidgetScale.y)
            }
            size[0] = r.width()
            size[1] = r.height()

            if (isWidget) {
                size[0] = (size[0] / scale).toInt()
                size[1] = (size[1] / scale).toInt()
            }
            return size
        } else {
            size[0] = Int.MAX_VALUE
            size[1] = Int.MAX_VALUE
            return size
        }
    }

    val wallpaperOffsetForCenterPage: Float
        get() {
            val pageScroll = getScrollForPage(pageNearestToCenterOfScreen)
            return mWallpaperOffset.wallpaperOffsetForScroll(pageScroll)
        }

    fun estimateItemPosition(cl: CellLayout, hCell: Int, vCell: Int, hSpan: Int, vSpan: Int): Rect {
        val r = Rect()
        cl.cellToRect(hCell, vCell, hSpan, vSpan, r)
        return r
    }

    override fun onDragStart(dragObject: DropTarget.DragObject, options: DragOptions) {
        if (ENFORCE_DRAG_EVENT_ORDER) {
            enforceDragParity("onDragStart", 0, 0)
        }

        val dragInfo = mDragInfo
        val dragCell = dragInfo?.cell
        if (dragCell != null) {
            val layout = dragCell.parent.parent as CellLayout
            layout.markCellsAsUnoccupiedForView(dragCell)
        }

        val outlineProvider = mOutlineProvider
        if (outlineProvider != null) {
            val dragView = dragObject.dragView
            if (dragView != null) {
                val preview = dragView.previewBitmap
                // The outline is used to visualize where the item will land if dropped
                outlineProvider.generateDragOutline(preview)
            }
        }

        updateChildrenLayersEnabled()

        // Do not add a new page if it is a accessible drag which was not started by the workspace.
        // We do not support accessibility drag from other sources and instead provide a direct
        // action for move/add to homescreen.
        // When a accessible drag is started by the folder, we only allow rearranging withing the
        // folder.
        val addNewPage = !(options.isAccessibleDrag && dragObject.dragSource !== this)

        if (addNewPage) {
            mDeferRemoveExtraEmptyScreen = false
            addExtraEmptyScreenOnDrag()

            if (dragObject.dragInfo!!.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET &&
                dragObject.dragSource !== this
            ) {
                // When dragging a widget from different source, move to a page which has
                // enough space to place this widget (after rearranging/resizing). We special case
                // widgets as they cannot be placed inside a folder.
                // Start at the current page and search right (on LTR) until finding a page with
                // enough space. Since an empty screen is the furthest right, a page must be found.
                val currentPage = pageNearestToCenterOfScreen
                for (pageIndex in currentPage until pageCount) {
                    val page = getPageAt(pageIndex) as CellLayout
                    if (page.hasReorderSolution(dragObject.dragInfo!!)) {
                        setCurrentPage(pageIndex)
                        break
                    }
                }
            }
        }

        // Always enter the spring loaded mode
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "Switching to SPRING_LOADED")
        }
        mLauncher.stateManager.goToState(SPRING_LOADED)
    }

    fun deferRemoveExtraEmptyScreen() {
        mDeferRemoveExtraEmptyScreen = true
    }

    override fun onDragEnd() {
        if (ENFORCE_DRAG_EVENT_ORDER) {
            enforceDragParity("onDragEnd", 0, 0)
        }

        if (!mDeferRemoveExtraEmptyScreen) {
            removeExtraEmptyScreen(true, mDragSourceInternal != null)
        }

        updateChildrenLayersEnabled()
        mDragInfo = null
        mOutlineProvider = null
        mDragSourceInternal = null
    }

    /**
     * Initializes various states for this workspace.
     */
    protected open fun initWorkspace() {
        mCurrentPage = DEFAULT_PAGE
        clipToPadding = false

        setupLayoutTransition()

        // Set the wallpaper dimensions when Launcher starts up
        setWallpaperDimension()
    }

    private fun setupLayoutTransition() {
        // We want to show layout transitions when pages are deleted, to close the gap.
        val transition = LayoutTransition()
        mLayoutTransition = transition
        transition.enableTransitionType(LayoutTransition.DISAPPEARING)
        transition.enableTransitionType(LayoutTransition.CHANGE_DISAPPEARING)
        transition.disableTransitionType(LayoutTransition.APPEARING)
        transition.disableTransitionType(LayoutTransition.CHANGE_APPEARING)
        layoutTransition = transition
    }

    internal fun enableLayoutTransitions() {
        layoutTransition = mLayoutTransition
    }

    internal fun disableLayoutTransitions() {
        layoutTransition = null
    }

    override fun onViewAdded(child: View) {
        if (child !is CellLayout) {
            throw IllegalArgumentException("A Workspace can only have CellLayout children.")
        }
        child.setOnInterceptTouchListener(this)
        child.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        super.onViewAdded(child)
    }

    /**
     * Initializes and binds the first page
     * @param qsb an existing qsb to recycle or null.
     */
    fun bindAndInitFirstWorkspaceScreen(qsbView: View?) {
        if (!BaseFlags.QSB_ON_FIRST_SCREEN) {
            return
        }
        // Add the first page
        val firstPage = insertNewWorkspaceScreen(FIRST_SCREEN_ID, 0)
        // Always add a QSB on the first screen.
        // In transposed layout, we add the QSB in the Grid. As workspace does not touch the
        // edges, we do not need a full width QSB.
        val qsb = qsbView ?: LayoutInflater.from(context)
            .inflate(R.layout.search_container_workspace, firstPage, false)

        val lp = CellLayout.LayoutParams(0, 0, firstPage.countX, 1)
        lp.canReorder = false
        if (!firstPage.addViewToCellLayout(qsb, 0, R.id.search_container_workspace, lp, true)) {
            Log.e(TAG, "Failed to add to item at (0, 0) to CellLayout")
        }
    }

    fun removeAllWorkspaceScreens() {
        // Disable all layout transitions before removing all pages to ensure that we don't get the
        // transition animations competing with us changing the scroll when we add pages
        disableLayoutTransitions()

        // Recycle the QSB widget
        val qsb = findViewById<View>(R.id.search_container_workspace)
        if (qsb != null) {
            (qsb.parent as ViewGroup).removeView(qsb)
        }

        // Remove the pages and clear the screen models
        removeFolderListeners()
        removeAllViews()
        mScreenOrder.clear()
        mWorkspaceScreens.clear()

        // Remove any deferred refresh callbacks
        mLauncher.mHandler.removeCallbacksAndMessages(DeferredWidgetRefresh::class.java)

        // Ensure that the first page is always present
        bindAndInitFirstWorkspaceScreen(qsb)

        // Re-enable the layout transitions
        enableLayoutTransitions()
    }

    fun insertNewWorkspaceScreenBeforeEmptyScreen(screenId: Int) {
        // Find the index to insert this view into.  If the empty screen exists, then
        // insert it before that.
        var insertIndex = mScreenOrder.indexOf(EXTRA_EMPTY_SCREEN_ID)
        if (insertIndex < 0) {
            insertIndex = mScreenOrder.size()
        }
        insertNewWorkspaceScreen(screenId, insertIndex)
    }

    fun insertNewWorkspaceScreen(screenId: Int) {
        insertNewWorkspaceScreen(screenId, childCount)
    }

    fun insertNewWorkspaceScreen(screenId: Int, insertIndex: Int): CellLayout {
        if (mWorkspaceScreens.containsKey(screenId)) {
            throw RuntimeException("Screen id $screenId already exists!")
        }

        // Inflate the cell layout, but do not add it automatically so that we can get the newly
        // created CellLayout.
        val newScreen = LayoutInflater.from(context).inflate(
            R.layout.workspace_screen, this, false /* attachToRoot */
        ) as CellLayout
        val grid = mLauncher.wallpaperDeviceProfile
        val paddingLeftRight = grid.cellLayoutPaddingLeftRightPx
        val paddingBottom = grid.cellLayoutBottomPaddingPx
        newScreen.setRotationMode(mLauncher.rotationMode)
        newScreen.setPadding(paddingLeftRight, 0, paddingLeftRight, paddingBottom)

        mWorkspaceScreens.put(screenId, newScreen)
        mScreenOrder.add(insertIndex, screenId)
        addView(newScreen, insertIndex)
        mStateTransitionAnimation.applyChildState(
            mLauncher.stateManager.state, newScreen, insertIndex
        )

        if (mLauncher.accessibilityDelegate.isInAccessibleDrag()) {
            newScreen.enableAccessibleDrag(true, CellLayout.WORKSPACE_ACCESSIBILITY_DRAG)
        }

        return newScreen
    }

    fun addExtraEmptyScreenOnDrag() {
        var lastChildOnScreen = false
        var childOnFinalScreen = false

        // Cancel any pending removal of empty screen
        mRemoveEmptyScreenRunnable = null

        val dragSourceInternal = mDragSourceInternal
        if (dragSourceInternal != null) {
            if (dragSourceInternal.childCount == 1) {
                lastChildOnScreen = true
            }
            val cl = dragSourceInternal.parent as CellLayout
            if (indexOfChild(cl) == childCount - 1) {
                childOnFinalScreen = true
            }
        }

        // If this is the last item on the final screen
        if (lastChildOnScreen && childOnFinalScreen) {
            return
        }
        if (!mWorkspaceScreens.containsKey(EXTRA_EMPTY_SCREEN_ID)) {
            insertNewWorkspaceScreen(EXTRA_EMPTY_SCREEN_ID)
        }
    }

    fun addExtraEmptyScreen(): Boolean {
        if (!mWorkspaceScreens.containsKey(EXTRA_EMPTY_SCREEN_ID)) {
            insertNewWorkspaceScreen(EXTRA_EMPTY_SCREEN_ID)
            return true
        }
        return false
    }

    private fun convertFinalScreenToEmptyScreenIfNecessary() {
        if (mLauncher.isWorkspaceLoading) {
            // Invalid and dangerous operation if workspace is loading
            return
        }

        if (hasExtraEmptyScreen() || mScreenOrder.size() == 0) return
        val finalScreenId = mScreenOrder.get(mScreenOrder.size() - 1)

        val finalScreen = mWorkspaceScreens.get(finalScreenId)!!

        // If the final screen is empty, convert it to the extra empty screen
        if (finalScreen.shortcutsAndWidgets.childCount == 0 && !finalScreen.isDropPending()) {
            mWorkspaceScreens.remove(finalScreenId)
            mScreenOrder.removeValue(finalScreenId)

            // if this is the last screen, convert it to the empty screen
            mWorkspaceScreens.put(EXTRA_EMPTY_SCREEN_ID, finalScreen)
            mScreenOrder.add(EXTRA_EMPTY_SCREEN_ID)
        }
    }

    fun removeExtraEmptyScreen(animate: Boolean, stripEmptyScreens: Boolean) {
        removeExtraEmptyScreenDelayed(animate, null, 0, stripEmptyScreens)
    }

    fun removeExtraEmptyScreenDelayed(
        animate: Boolean, onComplete: Runnable?,
        delay: Int, stripEmptyScreens: Boolean
    ) {
        if (mLauncher.isWorkspaceLoading) {
            // Don't strip empty screens if the workspace is still loading
            return
        }

        if (delay > 0) {
            postDelayed({
                removeExtraEmptyScreenDelayed(animate, onComplete, 0, stripEmptyScreens)
            }, delay.toLong())
            return
        }

        convertFinalScreenToEmptyScreenIfNecessary()
        if (hasExtraEmptyScreen()) {
            val emptyIndex = mScreenOrder.indexOf(EXTRA_EMPTY_SCREEN_ID)
            if (nextPage == emptyIndex) {
                snapToPage(nextPage - 1, SNAP_OFF_EMPTY_SCREEN_DURATION)
                fadeAndRemoveEmptyScreen(
                    SNAP_OFF_EMPTY_SCREEN_DURATION, FADE_EMPTY_SCREEN_DURATION,
                    onComplete, stripEmptyScreens
                )
            } else {
                snapToPage(nextPage, 0)
                fadeAndRemoveEmptyScreen(
                    0, FADE_EMPTY_SCREEN_DURATION,
                    onComplete, stripEmptyScreens
                )
            }
            return
        } else if (stripEmptyScreens) {
            // If we're not going to strip the empty screens after removing
            // the extra empty screen, do it right away.
            stripEmptyScreens()
        }

        onComplete?.run()
    }

    private fun fadeAndRemoveEmptyScreen(
        delay: Int, duration: Int, onComplete: Runnable?,
        stripEmptyScreens: Boolean
    ) {
        // XXX: Do we need to update LM workspace screens below?
        val cl = mWorkspaceScreens.get(EXTRA_EMPTY_SCREEN_ID)

        mRemoveEmptyScreenRunnable = Runnable {
            if (hasExtraEmptyScreen()) {
                mWorkspaceScreens.remove(EXTRA_EMPTY_SCREEN_ID)
                mScreenOrder.removeValue(EXTRA_EMPTY_SCREEN_ID)
                removeView(cl)
                if (stripEmptyScreens) {
                    stripEmptyScreens()
                }
                // Update the page indicator to reflect the removed page.
                showPageIndicatorAtCurrentScroll()
            }
        }

        val oa = ObjectAnimator.ofFloat(cl, ALPHA, 0f)
        oa.duration = duration.toLong()
        oa.startDelay = delay.toLong()
        oa.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mRemoveEmptyScreenRunnable?.run()
                onComplete?.run()
            }
        })
        oa.start()
    }

    fun hasExtraEmptyScreen(): Boolean {
        return mWorkspaceScreens.containsKey(EXTRA_EMPTY_SCREEN_ID) && childCount > 1
    }

    fun commitExtraEmptyScreen(): Int {
        if (mLauncher.isWorkspaceLoading) {
            // Invalid and dangerous operation if workspace is loading
            return -1
        }

        val cl = mWorkspaceScreens.get(EXTRA_EMPTY_SCREEN_ID)
        mWorkspaceScreens.remove(EXTRA_EMPTY_SCREEN_ID)
        mScreenOrder.removeValue(EXTRA_EMPTY_SCREEN_ID)

        val newId = LauncherSettings.Settings.call(
            context.contentResolver,
            LauncherSettings.Settings.METHOD_NEW_SCREEN_ID
        )!!.getInt(LauncherSettings.Settings.EXTRA_VALUE)
        mWorkspaceScreens.put(newId, cl)
        mScreenOrder.add(newId)

        return newId
    }

    override fun getHotseat(): Hotseat {
        return mLauncher.hotseat
    }

    override fun onAddDropTarget(target: DropTarget) {
        mDragController!!.addDropTarget(target)
    }

    override fun getScreenWithId(screenId: Int): CellLayout? {
        return mWorkspaceScreens.get(screenId)
    }

    fun getIdForScreen(layout: CellLayout): Int {
        val index = mWorkspaceScreens.indexOfValue(layout)
        if (index != -1) {
            return mWorkspaceScreens.keyAt(index)
        }
        return -1
    }

    fun getPageIndexForScreenId(screenId: Int): Int {
        return indexOfChild(mWorkspaceScreens.get(screenId))
    }

    fun getScreenIdForPageIndex(index: Int): Int {
        if (0 <= index && index < mScreenOrder.size()) {
            return mScreenOrder.get(index)
        }
        return -1
    }

    val screenOrder: IntArray
        get() = mScreenOrder

    fun stripEmptyScreens() {
        if (mLauncher.isWorkspaceLoading) {
            // Don't strip empty screens if the workspace is still loading.
            // This is dangerous and can result in data loss.
            return
        }

        if (isPageInTransition) {
            mStripScreensOnPageStopMoving = true
            return
        }

        val currentPage = nextPage
        val removeScreens = IntArray()
        val total = mWorkspaceScreens.size()
        for (i in 0 until total) {
            val id = mWorkspaceScreens.keyAt(i)
            val cl = mWorkspaceScreens.valueAt(i)
            // FIRST_SCREEN_ID can never be removed.
            if ((!BaseFlags.QSB_ON_FIRST_SCREEN || id > FIRST_SCREEN_ID) &&
                cl.shortcutsAndWidgets.childCount == 0
            ) {
                removeScreens.add(id)
            }
        }

        val isInAccessibleDrag = mLauncher.accessibilityDelegate.isInAccessibleDrag()

        // We enforce at least one page to add new items to. In the case that we remove the last
        // such screen, we convert the last screen to the empty screen
        val minScreens = 1

        var pageShift = 0
        for (i in 0 until removeScreens.size()) {
            val id = removeScreens.get(i)
            val cl = mWorkspaceScreens.get(id)!!
            mWorkspaceScreens.remove(id)
            mScreenOrder.removeValue(id)

            if (childCount > minScreens) {
                if (indexOfChild(cl) < currentPage) {
                    pageShift++
                }

                if (isInAccessibleDrag) {
                    cl.enableAccessibleDrag(false, CellLayout.WORKSPACE_ACCESSIBILITY_DRAG)
                }

                removeView(cl)
            } else {
                // if this is the last screen, convert it to the empty screen
                mRemoveEmptyScreenRunnable = null
                mWorkspaceScreens.put(EXTRA_EMPTY_SCREEN_ID, cl)
                mScreenOrder.add(EXTRA_EMPTY_SCREEN_ID)
            }
        }

        if (pageShift >= 0) {
            setCurrentPage(currentPage - pageShift)
        }
    }

    /**
     * Called directly from a CellLayout (not by the framework), after we've been added as a
     * listener via setOnInterceptTouchEventListener(). This allows us to tell the CellLayout
     * that it should intercept touch events, which is not something that is normally supported.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        return shouldConsumeTouch(v)
    }

    private fun shouldConsumeTouch(v: View): Boolean {
        return !workspaceIconsCanBeDragged() ||
                (!workspaceInModalState() && indexOfChild(v) != mCurrentPage)
    }

    val isSwitchingState: Boolean
        get() = mIsSwitchingState

    /** This differs from isSwitchingState in that we take into account how far the transition
     *  has completed.  */
    val isFinishedSwitchingState: Boolean
        get() = !mIsSwitchingState ||
                mTransitionProgress > FINISHED_SWITCHING_STATE_TRANSITION_PROGRESS

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean {
        if (workspaceInModalState() || !isFinishedSwitchingState) {
            // when the home screens are shrunken, shouldn't allow side-scrolling
            return false
        }
        return super.dispatchUnhandledMove(focused, direction)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            mXDown = ev.x
            mYDown = ev.y
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun determineScrollingStart(ev: MotionEvent) {
        if (!isFinishedSwitchingState) return

        val deltaX = ev.x - mXDown
        val absDeltaX = Math.abs(deltaX)
        val absDeltaY = Math.abs(ev.y - mYDown)

        if (absDeltaX.compareTo(0f) == 0) return

        val slope = absDeltaY / absDeltaX
        var theta = Math.atan(slope.toDouble()).toFloat()

        if (absDeltaX > mTouchSlop || absDeltaY > mTouchSlop) {
            cancelCurrentPageLongPress()
        }

        if (theta > MAX_SWIPE_ANGLE) {
            // Above MAX_SWIPE_ANGLE, we don't want to ever start scrolling the workspace
            return
        } else if (theta > START_DAMPING_TOUCH_SLOP_ANGLE) {
            // Above START_DAMPING_TOUCH_SLOP_ANGLE and below MAX_SWIPE_ANGLE, we want to
            // increase the touch slop to make it harder to begin scrolling the workspace. This
            // results in vertically scrolling widgets to more easily. The higher the angle, the
            // more we increase touch slop.
            theta -= START_DAMPING_TOUCH_SLOP_ANGLE
            val extraRatio = Math.sqrt(
                (theta / (MAX_SWIPE_ANGLE - START_DAMPING_TOUCH_SLOP_ANGLE)).toDouble()
            ).toFloat()
            super.determineScrollingStart(ev, 1 + TOUCH_SLOP_DAMPING_FACTOR * extraRatio)
        } else {
            // Below START_DAMPING_TOUCH_SLOP_ANGLE, we don't do anything special
            super.determineScrollingStart(ev)
        }
    }

    override fun onPageBeginTransition() {
        super.onPageBeginTransition()
        updateChildrenLayersEnabled()
    }

    override fun onPageEndTransition() {
        super.onPageEndTransition()
        updateChildrenLayersEnabled()

        val dragController = mDragController
        if (dragController != null && dragController.isDragging) {
            if (workspaceInModalState()) {
                // If we are in springloaded mode, then force an event to check if the current touch
                // is under a new page (to scroll to)
                dragController.forceTouchMove()
            }
        }

        if (mStripScreensOnPageStopMoving) {
            stripEmptyScreens()
            mStripScreensOnPageStopMoving = false
        }
    }

    override fun onScrollInteractionBegin() {
        super.onScrollInteractionBegin()
        mScrollInteractionBegan = true
    }

    override fun onScrollInteractionEnd() {
        super.onScrollInteractionEnd()
        mScrollInteractionBegan = false
        if (mStartedSendingScrollEvents) {
            mStartedSendingScrollEvents = false
            mLauncherOverlay!!.onScrollInteractionEnd()
        }
    }

    fun setLauncherOverlay(overlay: LauncherOverlay?) {
        mLauncherOverlay = overlay
        // A new overlay has been set. Reset event tracking
        mStartedSendingScrollEvents = false
        onOverlayScrollChanged(0f)
    }

    private fun isScrollingOverlay(): Boolean {
        return mLauncherOverlay != null &&
                ((mIsRtl && unboundedScrollX > mMaxScrollX) ||
                        (!mIsRtl && unboundedScrollX < mMinScrollX))
    }

    override fun snapToDestination() {
        // If we're overscrolling the overlay, we make sure to immediately reset the PagedView
        // to it's baseline position instead of letting the overscroll settle. The overlay handles
        // it's own settling, and every gesture to the overlay should be self-contained and start
        // from 0, so we zero it out here.
        if (isScrollingOverlay()) {
            // We reset mWasInOverscroll so that PagedView doesn't zero out the overscroll
            // interaction when we call snapToPageImmediately.
            mWasInOverscroll = false
            snapToPageImmediately(0)
        } else {
            super.snapToDestination()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)

        // Update the page indicator progress.
        val transition = layoutTransition
        val isTransitioning = mIsSwitchingState || (transition != null && transition.isRunning)
        if (!isTransitioning) {
            showPageIndicatorAtCurrentScroll()
        }

        updatePageAlphaValues()
        enableHwLayersOnVisiblePages()
    }

    fun showPageIndicatorAtCurrentScroll() {
        // With a single real page (the empty page offered while dragging does not count) there
        // is nothing to indicate, so the line stays hidden.
        val realPages = childCount -
                if (mWorkspaceScreens.containsKey(EXTRA_EMPTY_SCREEN_ID)) 1 else 0
        val indicator = mPageIndicator
        if (indicator != null && realPages > 1) {
            indicator.setScroll(scrollX, computeMaxScrollX())
        }
    }

    override fun overScroll(amount: Int) {
        val overlay = mLauncherOverlay
        val shouldScrollOverlay = overlay != null && !mScroller.isSpringing &&
                ((amount <= 0 && !mIsRtl) || (amount >= 0 && mIsRtl))

        val shouldZeroOverlay = overlay != null && mLastOverlayScroll != 0f &&
                ((amount >= 0 && !mIsRtl) || (amount <= 0 && mIsRtl))

        if (shouldScrollOverlay) {
            if (!mStartedSendingScrollEvents && mScrollInteractionBegan) {
                mStartedSendingScrollEvents = true
                overlay!!.onScrollInteractionBegin()
            }

            mLastOverlayScroll = Math.abs(amount.toFloat() / measuredWidth)
            overlay!!.onScrollChange(mLastOverlayScroll, mIsRtl)
        } else {
            dampedOverScroll(amount)
        }

        if (shouldZeroOverlay) {
            overlay!!.onScrollChange(0f, mIsRtl)
        }
    }

    override fun onOverscroll(amount: Int): Boolean {
        // Enforce overscroll on -1 direction
        if ((amount > 0 && !mIsRtl) || (amount < 0 && mIsRtl)) return false
        return super.onOverscroll(amount)
    }

    override fun shouldFlingForVelocity(velocityX: Int): Boolean {
        // When the overlay is moving, the fling or settle transition is controlled by the overlay.
        return Math.abs(mOverlayTranslation).compareTo(0f) == 0 &&
                super.shouldFlingForVelocity(velocityX)
    }

    /**
     * The overlay scroll is being controlled locally, just update our overlay effect
     */
    fun onOverlayScrollChanged(scrollIn: Float) {
        var scroll = scrollIn
        if (scroll.compareTo(1f) == 0) {
            mOverlayShown = true
            // Not announcing the overlay page for accessibility since it announces itself.
        } else if (scroll.compareTo(0f) == 0) {
            if (!mOverlayShown && mOverlayTranslation.compareTo(0f) != 0) {
                // When arriving to 0 overscroll from non-zero overscroll, announce page for
                // accessibility since default announcements were disabled while in overscroll
                // state.
                // Not doing this if mOverlayShown because in that case the accessibility service
                // will announce the launcher window description upon regaining focus after
                // switching from the overlay screen.
                announcePageForAccessibility()
            }
            mOverlayShown = false
            tryRunOverlayCallback()
        }

        val offset = 0f

        scroll = Math.max(scroll - offset, 0f)
        scroll = Math.min(1f, scroll / (1 - offset))

        val alpha = 1 - Interpolators.DEACCEL_3.getInterpolation(scroll)
        var transX = mLauncher.dragLayer.measuredWidth * scroll

        if (mIsRtl) {
            transX = -transX
        }
        mOverlayTranslation = transX

        // TODO(adamcohen): figure out a final effect here. We may need to recommend
        // different effects based on device performance. On at least one relatively high-end
        // device I've tried, translating the launcher causes things to get quite laggy.
        mLauncher.dragLayer.translationX = transX
        mLauncher.dragLayer.getAlphaProperty(ALPHA_INDEX_OVERLAY).value = alpha
    }

    /**
     * @return false if the callback is still pending
     */
    private fun tryRunOverlayCallback(): Boolean {
        val callback = mOnOverlayHiddenCallback
            ?: // Return true as no callback is pending. This is used by OnWindowFocusChangeListener
            // to remove itself if multiple focus handles were added.
            return true
        if (mOverlayShown || !hasWindowFocus()) {
            return false
        }

        callback.run()
        mOnOverlayHiddenCallback = null
        return true
    }

    /**
     * Runs the given callback when the minus one overlay is hidden. Specifically, it is run
     * when launcher's window has focus and the overlay is no longer being shown. If a callback
     * is already present, the new callback will chain off it so both are run.
     *
     * @return Whether the callback was deferred.
     */
    fun runOnOverlayHidden(callback: Runnable): Boolean {
        val oldCallback = mOnOverlayHiddenCallback
        if (oldCallback == null) {
            mOnOverlayHiddenCallback = callback
        } else {
            // Chain the new callback onto the previous callback(s).
            mOnOverlayHiddenCallback = Runnable {
                oldCallback.run()
                callback.run()
            }
        }
        if (!tryRunOverlayCallback()) {
            val observer = viewTreeObserver
            if (observer != null && observer.isAlive) {
                observer.addOnWindowFocusChangeListener(
                    object : ViewTreeObserver.OnWindowFocusChangeListener {
                        override fun onWindowFocusChanged(hasFocus: Boolean) {
                            if (tryRunOverlayCallback() && observer.isAlive) {
                                observer.removeOnWindowFocusChangeListener(this)
                            }
                        }
                    })
            }
            return true
        }
        return false
    }

    protected open fun setWallpaperDimension() {
        Executors.THREAD_POOL_EXECUTOR.execute {
            val size = LauncherAppState.getIDP(context).defaultWallpaperSize!!
            if (size.x != mWallpaperManager.desiredMinimumWidth ||
                size.y != mWallpaperManager.desiredMinimumHeight
            ) {
                mWallpaperManager.suggestDesiredDimensions(size.x, size.y)
            }
        }
    }

    fun lockWallpaperToDefaultPage() {
        mWallpaperOffset.setLockToDefaultPage(true)
    }

    fun unlockWallpaperFromDefaultPageOnNextLayout() {
        if (mWallpaperOffset.isLockedToDefaultPage()) {
            mUnlockWallpaperFromDefaultPageOnLayout = true
            requestLayout()
        }
    }

    override fun computeScroll() {
        super.computeScroll()
        mWallpaperOffset.syncWithScroll()
    }

    fun computeScrollWithoutInvalidation() {
        computeScrollHelper(false)
    }

    override fun determineScrollingStart(ev: MotionEvent, touchSlopScale: Float) {
        if (!isSwitchingState) {
            super.determineScrollingStart(ev, touchSlopScale)
        }
    }

    override fun announcePage(text: CharSequence) {
        // Don't announce if apps is on top of us.
        if (!mLauncher.isInState(ALL_APPS)) {
            super.announcePage(text)
        }
    }

    private fun updatePageAlphaValues() {
        // We need to check the isDragging case because updatePageAlphaValues is called between
        // goToState(SPRING_LOADED) and onStartStateTransition.
        if (!workspaceInModalState() && !mIsSwitchingState && mDragController?.isDragging != true) {
            val screenCenter = scrollX + measuredWidth / 2
            for (i in 0 until childCount) {
                val child = getChildAt(i) as CellLayout?
                if (child != null) {
                    val scrollProgress = getScrollProgress(screenCenter, child, i)
                    val alpha = 1 - Math.abs(scrollProgress)
                    if (mWorkspaceFadeInAdjacentScreens) {
                        child.shortcutsAndWidgets.alpha = alpha
                    } else {
                        // Pages that are off-screen aren't important for accessibility.
                        child.shortcutsAndWidgets.importantForAccessibility =
                            if (alpha > 0) IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }
                }
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val windowToken = windowToken
        mWallpaperOffset.setWindowToken(windowToken)
        computeScroll()
        mDragController?.setWindowToken(windowToken)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mWallpaperOffset.setWindowToken(null)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (mUnlockWallpaperFromDefaultPageOnLayout) {
            mWallpaperOffset.setLockToDefaultPage(false)
            mUnlockWallpaperFromDefaultPageOnLayout = false
        }
        if (mFirstLayout && mCurrentPage >= 0 && mCurrentPage < childCount) {
            mWallpaperOffset.syncWithScroll()
            mWallpaperOffset.jumpToFinal()
        }
        super.onLayout(changed, left, top, right, bottom)
        updatePageAlphaValues()
    }

    override fun getDescendantFocusability(): Int {
        if (workspaceInModalState()) {
            return ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        return super.getDescendantFocusability()
    }

    private fun workspaceInModalState(): Boolean {
        return !mLauncher.isInState(NORMAL)
    }

    private fun workspaceInScrollableState(): Boolean {
        return mLauncher.isInState(SPRING_LOADED) || !workspaceInModalState()
    }

    /** Returns whether a drag should be allowed to be started from the current workspace state.  */
    fun workspaceIconsCanBeDragged(): Boolean {
        return mLauncher.stateManager.state.workspaceIconsCanBeDragged
    }

    private fun updateChildrenLayersEnabled() {
        val enableChildrenLayers = mIsSwitchingState || isPageInTransition

        if (enableChildrenLayers != mChildrenLayersEnabled) {
            mChildrenLayersEnabled = enableChildrenLayers
            if (mChildrenLayersEnabled) {
                enableHwLayersOnVisiblePages()
            } else {
                for (i in 0 until pageCount) {
                    val cl = getChildAt(i) as CellLayout
                    cl.enableHardwareLayer(false)
                }
            }
        }
    }

    private fun enableHwLayersOnVisiblePages() {
        if (mChildrenLayersEnabled) {
            val screenCount = childCount

            val visibleScreens = visibleChildrenRange
            var leftScreen = visibleScreens[0]
            var rightScreen = visibleScreens[1]
            if (mForceDrawAdjacentPages) {
                // In overview mode, make sure that the two side pages are visible.
                leftScreen = Utilities.boundToRange(currentPage - 1, 0, rightScreen)
                rightScreen = Utilities.boundToRange(
                    currentPage + 1,
                    leftScreen, pageCount - 1
                )
            }

            if (leftScreen == rightScreen) {
                // make sure we're caching at least two pages always
                if (rightScreen < screenCount - 1) {
                    rightScreen++
                } else if (leftScreen > 0) {
                    leftScreen--
                }
            }

            for (i in 0 until screenCount) {
                val layout = getPageAt(i) as CellLayout
                // enable layers between left and right screen inclusive.
                val enableLayer = leftScreen <= i && i <= rightScreen
                layout.enableHardwareLayer(enableLayer)
            }
        }
    }

    fun onWallpaperTap(ev: MotionEvent) {
        val position = mTempXY
        getLocationOnScreen(position)

        val pointerIndex = ev.actionIndex
        position[0] += ev.getX(pointerIndex).toInt()
        position[1] += ev.getY(pointerIndex).toInt()

        mWallpaperManager.sendWallpaperCommand(
            windowToken,
            if (ev.action == MotionEvent.ACTION_UP) WallpaperManager.COMMAND_TAP
            else WallpaperManager.COMMAND_SECONDARY_TAP,
            position[0], position[1], 0, null
        )
    }

    fun prepareDragWithProvider(outlineProvider: DragPreviewProvider?) {
        mOutlineProvider = outlineProvider
    }

    fun snapToPageFromOverView(whichPage: Int) {
        snapToPage(whichPage, OVERVIEW_TRANSITION_MS, Interpolators.ZOOM_IN)
    }

    private fun onStartStateTransition(state: LauncherState) {
        mIsSwitchingState = true
        mTransitionProgress = 0f

        updateChildrenLayersEnabled()
    }

    private fun onEndStateTransition() {
        mIsSwitchingState = false
        mForceDrawAdjacentPages = false
        mTransitionProgress = 1f

        updateChildrenLayersEnabled()
        updateAccessibilityFlags()
    }

    /**
     * Sets the current workspace [LauncherState] and updates the UI without any animations
     */
    override fun setState(state: LauncherState) {
        onStartStateTransition(state)
        mStateTransitionAnimation.setState(state)
        onEndStateTransition()
    }

    /**
     * Sets the current workspace [LauncherState], then animates the UI
     */
    override fun setStateWithAnimation(
        toState: LauncherState,
        builder: AnimatorSetBuilder, config: AnimationConfig
    ) {
        val listener = StateTransitionListener(toState)
        mStateTransitionAnimation.setStateWithAnimation(toState, builder, config)

        // Invalidate the pages now, so that we have the visible pages before the
        // animation is started
        if (toState.hasMultipleVisiblePages) {
            mForceDrawAdjacentPages = true
        }
        invalidate() // This will call dispatchDraw(), which calls getVisiblePages().

        val stepAnimator = ValueAnimator.ofFloat(0f, 1f)
        stepAnimator.addUpdateListener(listener)
        stepAnimator.duration = config.duration
        stepAnimator.addListener(listener)
        builder.play(stepAnimator)
    }

    val stateTransitionAnimation: WorkspaceStateTransitionAnimation
        get() = mStateTransitionAnimation

    fun updateAccessibilityFlags() {
        // TODO: Update the accessibility flags appropriately when dragging.
        val accessibilityFlag = mLauncher.stateManager.state.workspaceAccessibilityFlag
        if (!mLauncher.accessibilityDelegate.isInAccessibleDrag()) {
            val total = pageCount
            for (i in 0 until total) {
                updateAccessibilityFlags(accessibilityFlag, getPageAt(i) as CellLayout)
            }
            importantForAccessibility = accessibilityFlag
        }
    }

    override fun createAccessibilityNodeInfo(): AccessibilityNodeInfo? {
        if (importantForAccessibility == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) {
            // TAPL tests verify that workspace is not present in Overview and AllApps states.
            // TAPL can work only if UIDevice is set up as setCompressedLayoutHeirarchy(false).
            // Hiding workspace from the tests when it's
            // IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS.
            return null
        }
        return super.createAccessibilityNodeInfo()
    }

    private fun updateAccessibilityFlags(accessibilityFlag: Int, page: CellLayout) {
        page.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        page.shortcutsAndWidgets.importantForAccessibility = accessibilityFlag
        page.contentDescription = null
        page.accessibilityDelegate = null
    }

    fun startDrag(cellInfo: CellLayout.CellInfo, options: DragOptions) {
        val child = cellInfo.cell!!
        mDragInfo = cellInfo
        child.visibility = INVISIBLE

        if (options.isAccessibleDrag) {
            mDragController!!.addDragListener(object : AccessibleDragListenerAdapter(
                this, CellLayout.WORKSPACE_ACCESSIBILITY_DRAG
            ) {
                override fun enableAccessibleDrag(enable: Boolean) {
                    super.enableAccessibleDrag(enable)
                    setEnableForLayout(mLauncher.hotseat, enable)
                }
            })
        }

        beginDragShared(child, this, options)
    }

    fun beginDragShared(child: View, source: DragSource, options: DragOptions) {
        val dragObject = child.tag
        if (dragObject !is ItemInfo) {
            val msg = "Drag started with a view that has no tag set. This " +
                    "will cause a crash (issue 11627249) down the line. " +
                    "View: " + child + "  tag: " + child.tag
            throw IllegalStateException(msg)
        }
        beginDragShared(child, source, dragObject, DragPreviewProvider(child), options)
    }

    fun beginDragShared(
        child: View, source: DragSource, dragObject: ItemInfo,
        previewProvider: DragPreviewProvider, dragOptions: DragOptions
    ): DragView {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_CONTEXT_MENU, "beginDragShared")
        }
        var iconScale = 1f
        if (child is BubbleTextView) {
            val icon = child.icon
            if (icon is FastBitmapDrawable) {
                iconScale = icon.animatedScale
            }
        }

        child.clearFocus()
        child.isPressed = false
        mOutlineProvider = previewProvider

        // The drag bitmap follows the touch point around on the screen
        val b = previewProvider.createDragBitmap()
        val halfPadding = previewProvider.previewPadding / 2

        val scale = previewProvider.getScaleAndPosition(b, mTempXY)
        val dragLayerX = mTempXY[0]
        var dragLayerY = mTempXY[1]

        val grid = mLauncher.deviceProfile
        var dragVisualizeOffset: Point? = null
        var dragRect: Rect? = null
        if (child is BubbleTextView) {
            dragRect = Rect()
            BubbleTextView.getIconBounds(child, dragRect, grid.iconSizePx)
            dragLayerY += dragRect.top
            // Note: The dragRect is used to calculate drag layer offsets, but the
            // dragVisualizeOffset in addition to the dragRect (the size) to position the outline.
            dragVisualizeOffset = Point(-halfPadding, halfPadding)
        } else if (child is FolderIcon) {
            val previewSize = grid.folderIconSizePx
            dragVisualizeOffset = Point(-halfPadding, halfPadding - child.paddingTop)
            dragRect = Rect(0, child.paddingTop, child.width, previewSize)
        } else if (previewProvider is ShortcutDragPreviewProvider) {
            dragVisualizeOffset = Point(-halfPadding, halfPadding)
        }

        // Clear the pressed state if necessary
        if (child is BubbleTextView) {
            child.clearPressedBackground()
        }

        val childParent = child.parent
        if (childParent is ShortcutAndWidgetContainer) {
            mDragSourceInternal = childParent
        }

        if (child is BubbleTextView && !dragOptions.isAccessibleDrag) {
            val popupContainer = PopupContainerWithArrow.showForIcon(child)
            if (popupContainer != null) {
                dragOptions.preDragCondition = popupContainer.createPreDragCondition()
            }
        }

        val dv = mDragController!!.startDrag(
            b, dragLayerX, dragLayerY, source,
            dragObject, dragVisualizeOffset, dragRect, scale * iconScale, scale, dragOptions
        )
        dv.intrinsicIconScaleFactor = dragOptions.intrinsicIconScaleFactor
        return dv
    }

    private fun transitionStateShouldAllowDrop(): Boolean {
        return (!isSwitchingState || mTransitionProgress > ALLOW_DROP_TRANSITION_PROGRESS) &&
                workspaceIconsCanBeDragged()
    }

    /**
     * {@inheritDoc}
     */
    override fun acceptDrop(d: DropTarget.DragObject): Boolean {
        // If it's an external drop (e.g. from All Apps), check if it should be accepted
        val dropTargetLayout = mDropToLayout
        if (d.dragSource !== this) {
            // Don't accept the drop if we're not over a screen at time of drop
            if (dropTargetLayout == null) {
                return false
            }
            if (!transitionStateShouldAllowDrop()) return false

            mDragViewVisualCenter = d.getVisualCenter(mDragViewVisualCenter)

            // We want the point to be mapped to the dragTarget.
            mapPointFromDropLayout(dropTargetLayout, mDragViewVisualCenter)

            val spanX: Int
            val spanY: Int
            val dragCellInfo = mDragInfo
            val dragInfo = d.dragInfo!!
            if (dragCellInfo != null) {
                spanX = dragCellInfo.spanX
                spanY = dragCellInfo.spanY
            } else {
                spanX = dragInfo.spanX
                spanY = dragInfo.spanY
            }

            var minSpanX = spanX
            var minSpanY = spanY
            if (dragInfo is PendingAddWidgetInfo) {
                minSpanX = dragInfo.minSpanX
                minSpanY = dragInfo.minSpanY
            }

            mTargetCell = findNearestArea(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, dropTargetLayout,
                mTargetCell
            )
            val distance = dropTargetLayout.getDistanceFromCell(
                mDragViewVisualCenter[0], mDragViewVisualCenter[1], mTargetCell
            )
            if (mCreateUserFolderOnDrop && willCreateUserFolder(
                    dragInfo, dropTargetLayout, mTargetCell, distance, true
                )
            ) {
                return true
            }

            if (mAddToExistingFolderOnDrop && willAddToExistingUserFolder(
                    dragInfo, dropTargetLayout, mTargetCell, distance
                )
            ) {
                return true
            }

            val resultSpan = kotlin.IntArray(2)
            mTargetCell = dropTargetLayout.performReorder(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, spanX, spanY,
                null, mTargetCell, resultSpan, CellLayout.MODE_ACCEPT_DROP
            )
            val foundCell = mTargetCell[0] >= 0 && mTargetCell[1] >= 0

            // Don't accept the drop if there's no room for the item
            if (!foundCell) {
                onNoCellFound(dropTargetLayout)
                return false
            }
        }

        val screenId = getIdForScreen(dropTargetLayout!!)
        if (screenId == EXTRA_EMPTY_SCREEN_ID) {
            commitExtraEmptyScreen()
        }

        return true
    }

    internal fun willCreateUserFolder(
        info: ItemInfo, target: CellLayout, targetCell: kotlin.IntArray,
        distance: Float, considerTimeout: Boolean
    ): Boolean {
        if (distance > mMaxDistanceForFolderCreation) return false
        val dropOverView = target.getChildAt(targetCell[0], targetCell[1])
        return willCreateUserFolder(info, dropOverView, considerTimeout)
    }

    internal fun willCreateUserFolder(info: ItemInfo, dropOverView: View?, considerTimeout: Boolean): Boolean {
        if (dropOverView != null) {
            val lp = dropOverView.layoutParams as CellLayout.LayoutParams
            if (lp.useTmpCoords && (lp.tmpCellX != lp.cellX || lp.tmpCellY != lp.cellY)) {
                return false
            }
        }

        var hasntMoved = false
        val dragInfo = mDragInfo
        if (dragInfo != null) {
            hasntMoved = dropOverView === dragInfo.cell
        }

        if (dropOverView == null || hasntMoved || (considerTimeout && !mCreateUserFolderOnDrop)) {
            return false
        }

        val aboveShortcut = dropOverView.tag is WorkspaceItemInfo
        val willBecomeShortcut = info.itemType == ITEM_TYPE_APPLICATION ||
                info.itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT ||
                info.itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT

        return aboveShortcut && willBecomeShortcut
    }

    internal fun willAddToExistingUserFolder(
        dragInfo: ItemInfo, target: CellLayout, targetCell: kotlin.IntArray,
        distance: Float
    ): Boolean {
        if (distance > mMaxDistanceForFolderCreation) return false
        val dropOverView = target.getChildAt(targetCell[0], targetCell[1])
        return willAddToExistingUserFolder(dragInfo, dropOverView)
    }

    internal fun willAddToExistingUserFolder(dragInfo: ItemInfo, dropOverView: View?): Boolean {
        if (dropOverView != null) {
            val lp = dropOverView.layoutParams as CellLayout.LayoutParams
            if (lp.useTmpCoords && (lp.tmpCellX != lp.cellX || lp.tmpCellY != lp.cellY)) {
                return false
            }
        }

        if (dropOverView is FolderIcon) {
            if (dropOverView.acceptDrop(dragInfo)) {
                return true
            }
        }
        return false
    }

    internal fun createUserFolderIfNecessary(
        newView: View, container: Int, target: CellLayout,
        targetCell: kotlin.IntArray, distance: Float, external: Boolean, dragView: DragView?
    ): Boolean {
        if (distance > mMaxDistanceForFolderCreation) return false
        val v = target.getChildAt(targetCell[0], targetCell[1])

        var hasntMoved = false
        val dragInfo = mDragInfo
        if (dragInfo != null) {
            val cellParent = getParentCellLayoutForView(dragInfo.cell)
            hasntMoved = (dragInfo.cellX == targetCell[0] &&
                    dragInfo.cellY == targetCell[1]) && cellParent === target
        }

        if (v == null || hasntMoved || !mCreateUserFolderOnDrop) return false
        mCreateUserFolderOnDrop = false
        val screenId = getIdForScreen(target)

        val aboveShortcut = v.tag is WorkspaceItemInfo
        val willBecomeShortcut = newView.tag is WorkspaceItemInfo

        if (aboveShortcut && willBecomeShortcut) {
            val sourceInfo = newView.tag as WorkspaceItemInfo
            val destInfo = v.tag as WorkspaceItemInfo
            // if the drag started here, we need to remove it from the workspace
            if (!external) {
                getParentCellLayoutForView(dragInfo!!.cell)!!.removeView(dragInfo.cell)
            }

            val folderLocation = Rect()
            val scale = mLauncher.dragLayer.getDescendantRectRelativeToSelf(v, folderLocation)
            target.removeView(v)

            val fi = mLauncher.addFolder(target, container, screenId, targetCell[0], targetCell[1])
            destInfo.cellX = -1
            destInfo.cellY = -1
            sourceInfo.cellX = -1
            sourceInfo.cellY = -1

            // If the dragView is null, we can't animate
            val animate = dragView != null
            if (animate) {
                // In order to keep everything continuous, we hand off the currently rendered
                // folder background to the newly created icon. This preserves animation state.
                fi.folderBackground = mFolderCreateBg!!
                mFolderCreateBg = PreviewBackground()
                fi.performCreateAnimation(destInfo, v, sourceInfo, dragView!!, folderLocation, scale)
            } else {
                fi.prepareCreateAnimation(v)
                fi.addItem(destInfo)
                fi.addItem(sourceInfo)
            }
            return true
        }
        return false
    }

    internal fun addToExistingFolderIfNecessary(
        newView: View, target: CellLayout, targetCell: kotlin.IntArray,
        distance: Float, d: DropTarget.DragObject, external: Boolean
    ): Boolean {
        if (distance > mMaxDistanceForFolderCreation) return false

        val dropOverView = target.getChildAt(targetCell[0], targetCell[1])
        if (!mAddToExistingFolderOnDrop) return false
        mAddToExistingFolderOnDrop = false

        if (dropOverView is FolderIcon) {
            if (dropOverView.acceptDrop(d.dragInfo!!)) {
                dropOverView.onDrop(d, false /* itemReturnedOnFailedDrop */)

                // if the drag started here, we need to remove it from the workspace
                if (!external) {
                    val dragInfo = mDragInfo!!
                    getParentCellLayoutForView(dragInfo.cell)!!.removeView(dragInfo.cell)
                }
                return true
            }
        }
        return false
    }

    override fun prepareAccessibilityDrop() {}

    override fun onDrop(d: DropTarget.DragObject, options: DragOptions) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "Workspace.onDrop")
        }
        mDragViewVisualCenter = d.getVisualCenter(mDragViewVisualCenter)
        val dropTargetLayout = mDropToLayout

        // We want the point to be mapped to the dragTarget.
        if (dropTargetLayout != null) {
            mapPointFromDropLayout(dropTargetLayout, mDragViewVisualCenter)
        }

        var droppedOnOriginalCell = false

        var snapScreen = -1
        var resizeOnDrop = false
        val dragInfo = mDragInfo
        if (d.dragSource !== this || dragInfo == null) {
            val touchXY = intArrayOf(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt()
            )
            onDropExternal(touchXY, dropTargetLayout, d)
        } else {
            val cell = dragInfo.cell!!
            var droppedOnOriginalCellDuringTransition = false
            var onCompleteRunnable: Runnable? = null

            if (dropTargetLayout != null && !d.cancelled) {
                // Move internally
                val hasMovedLayouts = getParentCellLayoutForView(cell) !== dropTargetLayout
                val hasMovedIntoHotseat = mLauncher.isHotseatLayout(dropTargetLayout)
                val container = if (hasMovedIntoHotseat) {
                    LauncherSettings.Favorites.CONTAINER_HOTSEAT
                } else {
                    LauncherSettings.Favorites.CONTAINER_DESKTOP
                }
                val screenId = if (mTargetCell[0] < 0) {
                    dragInfo.screenId
                } else {
                    getIdForScreen(dropTargetLayout)
                }
                val spanX = dragInfo.spanX
                val spanY = dragInfo.spanY
                // First we find the cell nearest to point at which the item is
                // dropped, without any consideration to whether there is an item there.

                mTargetCell = findNearestArea(
                    mDragViewVisualCenter[0].toInt(),
                    mDragViewVisualCenter[1].toInt(), spanX, spanY, dropTargetLayout, mTargetCell
                )
                val distance = dropTargetLayout.getDistanceFromCell(
                    mDragViewVisualCenter[0], mDragViewVisualCenter[1], mTargetCell
                )

                // If the item being dropped is a shortcut and the nearest drop
                // cell also contains a shortcut, then create a folder with the two shortcuts.
                if (createUserFolderIfNecessary(
                        cell, container,
                        dropTargetLayout, mTargetCell, distance, false, d.dragView
                    ) ||
                    addToExistingFolderIfNecessary(
                        cell, dropTargetLayout, mTargetCell,
                        distance, d, false
                    )
                ) {
                    mLauncher.stateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())
                    return
                }

                // Aside from the special case where we're dropping a shortcut onto a shortcut,
                // we need to find the nearest cell location that is vacant
                val item = d.dragInfo!!
                var minSpanX = item.spanX
                var minSpanY = item.spanY
                if (item.minSpanX > 0 && item.minSpanY > 0) {
                    minSpanX = item.minSpanX
                    minSpanY = item.minSpanY
                }

                droppedOnOriginalCell = item.screenId == screenId && item.container == container &&
                        item.cellX == mTargetCell[0] && item.cellY == mTargetCell[1]
                droppedOnOriginalCellDuringTransition = droppedOnOriginalCell && mIsSwitchingState

                // When quickly moving an item, a user may accidentally rearrange their
                // workspace. So instead we move the icon back safely to its original position.
                val returnToOriginalCellToPreventShuffling = !isFinishedSwitchingState &&
                        !droppedOnOriginalCellDuringTransition && !dropTargetLayout
                    .isRegionVacant(mTargetCell[0], mTargetCell[1], spanX, spanY)
                val resultSpan = kotlin.IntArray(2)
                if (returnToOriginalCellToPreventShuffling) {
                    mTargetCell[1] = -1
                    mTargetCell[0] = -1
                } else {
                    mTargetCell = dropTargetLayout.performReorder(
                        mDragViewVisualCenter[0].toInt(),
                        mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, spanX, spanY, cell,
                        mTargetCell, resultSpan, CellLayout.MODE_ON_DROP
                    )
                }

                val foundCell = mTargetCell[0] >= 0 && mTargetCell[1] >= 0

                // if the widget resizes on drop
                if (foundCell && cell is AppWidgetHostView &&
                    (resultSpan[0] != item.spanX || resultSpan[1] != item.spanY)
                ) {
                    resizeOnDrop = true
                    item.spanX = resultSpan[0]
                    item.spanY = resultSpan[1]
                    AppWidgetResizeFrame.updateWidgetSizeRanges(
                        cell, mLauncher, resultSpan[0], resultSpan[1]
                    )
                }

                if (foundCell) {
                    if (getScreenIdForPageIndex(mCurrentPage) != screenId && !hasMovedIntoHotseat) {
                        snapScreen = getPageIndexForScreenId(screenId)
                        snapToPage(snapScreen)
                    }

                    val info = cell.tag as ItemInfo
                    if (hasMovedLayouts) {
                        // Reparent the view
                        val parentCell = getParentCellLayoutForView(cell)
                        if (parentCell != null) {
                            parentCell.removeView(cell)
                        } else if (BaseFlags.IS_DOGFOOD_BUILD) {
                            throw NullPointerException("mDragInfo.cell has null parent")
                        }
                        addInScreen(
                            cell, container, screenId, mTargetCell[0], mTargetCell[1],
                            info.spanX, info.spanY
                        )
                    }

                    // update the item's position after drop
                    val lp = cell.layoutParams as CellLayout.LayoutParams
                    lp.tmpCellX = mTargetCell[0]
                    lp.cellX = lp.tmpCellX
                    lp.tmpCellY = mTargetCell[1]
                    lp.cellY = lp.tmpCellY
                    lp.cellHSpan = item.spanX
                    lp.cellVSpan = item.spanY
                    lp.isLockedToGrid = true

                    if (container != LauncherSettings.Favorites.CONTAINER_HOTSEAT &&
                        cell is LauncherAppWidgetHostView
                    ) {
                        val cellLayout: CellLayout = dropTargetLayout

                        // We post this call so that the widget has a chance to be placed
                        // in its final location

                        val pInfo = cell.appWidgetInfo as LauncherAppWidgetProviderInfo?
                        if (pInfo != null && (pInfo.resizeMode != AppWidgetProviderInfo.RESIZE_NONE ||
                                    pInfo.minSpanX > 1 || pInfo.minSpanY > 1) &&
                            !d.accessibleDrag
                        ) {
                            onCompleteRunnable = Runnable {
                                if (!isPageInTransition) {
                                    AppWidgetResizeFrame.showForWidget(cell, cellLayout)
                                }
                            }
                        }
                    }

                    mLauncher.modelWriter.modifyItemInDatabase(
                        info, container, screenId,
                        lp.cellX, lp.cellY, item.spanX, item.spanY
                    )
                } else {
                    if (!returnToOriginalCellToPreventShuffling) {
                        onNoCellFound(dropTargetLayout)
                    }

                    // If we can't find a drop location, we return the item to its original position
                    val lp = cell.layoutParams as CellLayout.LayoutParams
                    mTargetCell[0] = lp.cellX
                    mTargetCell[1] = lp.cellY
                    val layout = cell.parent.parent as CellLayout
                    layout.markCellsAsOccupiedForView(cell)
                }
            }

            val parent = cell.parent.parent as CellLayout
            val dragView = d.dragView!!
            if (dragView.hasDrawn()) {
                if (droppedOnOriginalCellDuringTransition) {
                    // Animate the item to its original position, while simultaneously exiting
                    // spring-loaded mode so the page meets the icon where it was picked up.
                    mLauncher.dragController.animateDragViewToOriginalPosition(
                        onCompleteRunnable, cell, SPRING_LOADED_TRANSITION_MS
                    )
                    mLauncher.stateManager.goToState(NORMAL)
                    mLauncher.dropTargetBar.onDragEnd()
                    parent.onDropChild(cell)
                    return
                }
                val info = cell.tag as ItemInfo
                val isWidget = info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET ||
                        info.itemType == LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET
                if (isWidget) {
                    val animationType = if (resizeOnDrop) ANIMATE_INTO_POSITION_AND_RESIZE
                    else ANIMATE_INTO_POSITION_AND_DISAPPEAR
                    animateWidgetDrop(info, parent, dragView, null, animationType, cell, false)
                } else {
                    val duration = if (snapScreen < 0) -1 else ADJACENT_SCREEN_DROP_DURATION
                    mLauncher.dragLayer.animateViewIntoPosition(dragView, cell, duration, this)
                }
            } else {
                d.deferDragViewCleanupPostAnimation = false
                cell.visibility = VISIBLE
            }
            parent.onDropChild(cell)

            mLauncher.stateManager.goToState(
                NORMAL, SPRING_LOADED_EXIT_DELAY.toLong(), onCompleteRunnable
            )
        }

        if (d.stateAnnouncer != null && !droppedOnOriginalCell) {
            d.stateAnnouncer!!.completeAction(R.string.item_moved)
        }
    }

    fun onNoCellFound(dropTargetLayout: View?) {
        val strId = if (mLauncher.isHotseatLayout(dropTargetLayout)) {
            R.string.hotseat_out_of_space
        } else {
            R.string.out_of_space
        }
        Toast.makeText(mLauncher, mLauncher.getString(strId), Toast.LENGTH_SHORT).show()
    }

    /**
     * Computes the area relative to dragLayer which is used to display a page.
     */
    fun getPageAreaRelativeToDragLayer(outArea: Rect) {
        val child = getChildAt(nextPage) as CellLayout? ?: return

        val boundingLayout = child.shortcutsAndWidgets
        mLauncher.dragLayer.getDescendantRectRelativeToSelf(boundingLayout, outArea)
    }

    override fun onDragEnter(d: DropTarget.DragObject) {
        if (ENFORCE_DRAG_EVENT_ORDER) {
            enforceDragParity("onDragEnter", 1, 1)
        }

        mCreateUserFolderOnDrop = false
        mAddToExistingFolderOnDrop = false

        mDropToLayout = null
        mDragViewVisualCenter = d.getVisualCenter(mDragViewVisualCenter)
        setDropLayoutForDragObject(d, mDragViewVisualCenter[0], mDragViewVisualCenter[1])
    }

    override fun onDragExit(d: DropTarget.DragObject) {
        if (ENFORCE_DRAG_EVENT_ORDER) {
            enforceDragParity("onDragExit", -1, 0)
        }

        // Here we store the final page that will be dropped to, if the workspace in fact
        // receives the drop
        mDropToLayout = mDragTargetLayout
        if (mDragMode == DRAG_MODE_CREATE_FOLDER) {
            mCreateUserFolderOnDrop = true
        } else if (mDragMode == DRAG_MODE_ADD_TO_FOLDER) {
            mAddToExistingFolderOnDrop = true
        }

        // Reset the previous drag target
        setCurrentDropLayout(null)
        setCurrentDragOverlappingLayout(null)

        mSpringLoadedDragController!!.cancel()
    }

    private fun enforceDragParity(event: String, update: Int, expectedValue: Int) {
        enforceDragParity(this, event, update, expectedValue)
        for (i in 0 until childCount) {
            enforceDragParity(getChildAt(i), event, update, expectedValue)
        }
    }

    private fun enforceDragParity(v: View, event: String, update: Int, expectedValue: Int) {
        val tag = v.getTag(R.id.drag_event_parity)
        var value = if (tag == null) 0 else tag as Int
        value += update
        v.setTag(R.id.drag_event_parity, value)

        if (value != expectedValue) {
            Log.e(TAG, "$event: Drag contract violated: $value")
        }
    }

    internal fun setCurrentDropLayout(layout: CellLayout?) {
        mDragTargetLayout?.let {
            it.revertTempState()
            it.onDragExit()
        }
        mDragTargetLayout = layout
        mDragTargetLayout?.onDragEnter()
        cleanupReorder(true)
        cleanupFolderCreation()
        setCurrentDropOverCell(-1, -1)
    }

    internal fun setCurrentDragOverlappingLayout(layout: CellLayout?) {
        mDragOverlappingLayout?.setIsDragOverlapping(false)
        mDragOverlappingLayout = layout
        mDragOverlappingLayout?.setIsDragOverlapping(true)
        // Invalidating the scrim will also force this CellLayout
        // to be invalidated so that it is highlighted if necessary.
        mLauncher.dragLayer.scrim.invalidate()
    }

    val currentDragOverlappingLayout: CellLayout?
        get() = mDragOverlappingLayout

    internal fun setCurrentDropOverCell(x: Int, y: Int) {
        if (x != mDragOverX || y != mDragOverY) {
            mDragOverX = x
            mDragOverY = y
            setDragMode(DRAG_MODE_NONE)
        }
    }

    internal fun setDragMode(dragMode: Int) {
        if (dragMode != mDragMode) {
            if (dragMode == DRAG_MODE_NONE) {
                cleanupAddToFolder()
                // We don't want to cancel the re-order alarm every time the target cell changes
                // as this feels to slow / unresponsive.
                cleanupReorder(false)
                cleanupFolderCreation()
            } else if (dragMode == DRAG_MODE_ADD_TO_FOLDER) {
                cleanupReorder(true)
                cleanupFolderCreation()
            } else if (dragMode == DRAG_MODE_CREATE_FOLDER) {
                cleanupAddToFolder()
                cleanupReorder(true)
            } else if (dragMode == DRAG_MODE_REORDER) {
                cleanupAddToFolder()
                cleanupFolderCreation()
            }
            mDragMode = dragMode
        }
    }

    private fun cleanupFolderCreation() {
        mFolderCreateBg?.animateToRest()
        mFolderCreationAlarm.setOnAlarmListener(null)
        mFolderCreationAlarm.cancelAlarm()
    }

    private fun cleanupAddToFolder() {
        val icon = mDragOverFolderIcon
        if (icon != null) {
            icon.onDragExit()
            mDragOverFolderIcon = null
        }
    }

    private fun cleanupReorder(cancelAlarm: Boolean) {
        // Any pending reorders are canceled
        if (cancelAlarm) {
            mReorderAlarm.cancelAlarm()
        }
        mLastReorderX = -1
        mLastReorderY = -1
    }

    /*
     *
     * Convert the 2D coordinate xy from the parent View's coordinate space to this CellLayout's
     * coordinate space. The argument xy is modified with the return result.
     */
    private fun mapPointFromSelfToChild(v: View, xy: FloatArray) {
        xy[0] = xy[0] - v.left
        xy[1] = xy[1] - v.top
    }

    internal fun isPointInSelfOverHotseat(x: Int, y: Int): Boolean {
        mTempFXY[0] = x.toFloat()
        mTempFXY[1] = y.toFloat()
        mLauncher.dragLayer.getDescendantCoordRelativeToSelf(this, mTempFXY, true)
        val hotseat: View = mLauncher.hotseat
        return mTempFXY[0] >= hotseat.left &&
                mTempFXY[0] <= hotseat.right &&
                mTempFXY[1] >= hotseat.top &&
                mTempFXY[1] <= hotseat.bottom
    }

    /**
     * Updates the point in {@param xy} to point to the co-ordinate space of {@param layout}
     * @param layout either hotseat of a page in workspace
     * @param xy the point location in workspace co-ordinate space
     */
    private fun mapPointFromDropLayout(layout: CellLayout, xy: FloatArray) {
        if (mLauncher.isHotseatLayout(layout)) {
            mLauncher.dragLayer.getDescendantCoordRelativeToSelf(this, xy, true)
            mLauncher.dragLayer.mapCoordInSelfToDescendant(layout, xy)
        } else {
            mapPointFromSelfToChild(layout, xy)
        }
    }

    private fun isDragWidget(d: DropTarget.DragObject): Boolean {
        return d.dragInfo is LauncherAppWidgetInfo || d.dragInfo is PendingAddWidgetInfo
    }

    override fun onDragOver(d: DropTarget.DragObject) {
        // Skip drag over events while we are dragging over side pages
        if (!transitionStateShouldAllowDrop()) return

        val item = d.dragInfo
        if (item == null) {
            if (BaseFlags.IS_DOGFOOD_BUILD) {
                throw NullPointerException("DragObject has null info")
            }
            return
        }

        // Ensure that we have proper spans for the item that we are dropping
        if (item.spanX < 0 || item.spanY < 0) throw RuntimeException("Improper spans found")
        mDragViewVisualCenter = d.getVisualCenter(mDragViewVisualCenter)

        val child = mDragInfo?.cell
        if (setDropLayoutForDragObject(d, mDragViewVisualCenter[0], mDragViewVisualCenter[1])) {
            if (mLauncher.isHotseatLayout(mDragTargetLayout)) {
                mSpringLoadedDragController!!.cancel()
            } else {
                mSpringLoadedDragController!!.setAlarm(mDragTargetLayout)
            }
        }

        // Handle the drag over
        val dragTargetLayout = mDragTargetLayout
        if (dragTargetLayout != null) {
            // We want the point to be mapped to the dragTarget.
            mapPointFromDropLayout(dragTargetLayout, mDragViewVisualCenter)

            var minSpanX = item.spanX
            var minSpanY = item.spanY
            if (item.minSpanX > 0 && item.minSpanY > 0) {
                minSpanX = item.minSpanX
                minSpanY = item.minSpanY
            }

            mTargetCell = findNearestArea(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY,
                dragTargetLayout, mTargetCell
            )
            val reorderX = mTargetCell[0]
            val reorderY = mTargetCell[1]

            setCurrentDropOverCell(mTargetCell[0], mTargetCell[1])

            val targetCellDistance = dragTargetLayout.getDistanceFromCell(
                mDragViewVisualCenter[0], mDragViewVisualCenter[1], mTargetCell
            )

            manageFolderFeedback(dragTargetLayout, mTargetCell, targetCellDistance, d)

            val nearestDropOccupied = dragTargetLayout.isNearestDropLocationOccupied(
                mDragViewVisualCenter[0].toInt(), mDragViewVisualCenter[1].toInt(), item.spanX,
                item.spanY, child, mTargetCell
            )

            if (!nearestDropOccupied) {
                dragTargetLayout.visualizeDropLocation(
                    child, mOutlineProvider,
                    mTargetCell[0], mTargetCell[1], item.spanX, item.spanY, false, d
                )
            } else if ((mDragMode == DRAG_MODE_NONE || mDragMode == DRAG_MODE_REORDER) &&
                !mReorderAlarm.alarmPending() && (mLastReorderX != reorderX ||
                        mLastReorderY != reorderY)
            ) {
                val resultSpan = kotlin.IntArray(2)
                dragTargetLayout.performReorder(
                    mDragViewVisualCenter[0].toInt(),
                    mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, item.spanX, item.spanY,
                    child, mTargetCell, resultSpan, CellLayout.MODE_SHOW_REORDER_HINT
                )

                // Otherwise, if we aren't adding to or creating a folder and there's no pending
                // reorder, then we schedule a reorder
                val listener = ReorderAlarmListener(
                    mDragViewVisualCenter,
                    minSpanX, minSpanY, item.spanX, item.spanY, d, child
                )
                mReorderAlarm.setOnAlarmListener(listener)
                mReorderAlarm.setAlarm(REORDER_TIMEOUT.toLong())
            }

            if (mDragMode == DRAG_MODE_CREATE_FOLDER || mDragMode == DRAG_MODE_ADD_TO_FOLDER ||
                !nearestDropOccupied
            ) {
                mDragTargetLayout?.revertTempState()
            }
        }
    }

    /**
     * Updates [mDragTargetLayout] and [mDragOverlappingLayout]
     * based on the DragObject's position.
     *
     * The layout will be:
     * - The Hotseat if the drag object is over it
     * - A side page if we are in spring-loaded mode and the drag object is over it
     * - The current page otherwise
     *
     * @return whether the layout is different from the current [mDragTargetLayout].
     */
    private fun setDropLayoutForDragObject(d: DropTarget.DragObject, centerX: Float, centerY: Float): Boolean {
        var layout: CellLayout? = null
        // Test to see if we are over the hotseat first
        if (!isDragWidget(d)) {
            if (isPointInSelfOverHotseat(d.x, d.y)) {
                layout = mLauncher.hotseat
            }
        }

        val nextPage = nextPage
        if (layout == null && !isPageInTransition) {
            // Check if the item is dragged over left page
            mTempTouchCoordinates[0] = Math.min(centerX, d.x.toFloat())
            mTempTouchCoordinates[1] = d.y.toFloat()
            layout = verifyInsidePage(nextPage + if (mIsRtl) 1 else -1, mTempTouchCoordinates)
        }

        if (layout == null && !isPageInTransition) {
            // Check if the item is dragged over right page
            mTempTouchCoordinates[0] = Math.max(centerX, d.x.toFloat())
            mTempTouchCoordinates[1] = d.y.toFloat()
            layout = verifyInsidePage(nextPage + if (mIsRtl) -1 else 1, mTempTouchCoordinates)
        }

        // Always pick the current page.
        if (layout == null && nextPage >= 0 && nextPage < pageCount) {
            layout = getChildAt(nextPage) as CellLayout
        }
        if (layout !== mDragTargetLayout) {
            setCurrentDropLayout(layout)
            setCurrentDragOverlappingLayout(layout)
            return true
        }
        return false
    }

    /**
     * Returns the child CellLayout if the point is inside the page coordinates, null otherwise.
     */
    private fun verifyInsidePage(pageNo: Int, touchXy: FloatArray): CellLayout? {
        if (pageNo >= 0 && pageNo < pageCount) {
            val cl = getChildAt(pageNo) as CellLayout
            mapPointFromSelfToChild(cl, touchXy)
            if (touchXy[0] >= 0 && touchXy[0] <= cl.width &&
                touchXy[1] >= 0 && touchXy[1] <= cl.height
            ) {
                // This point is inside the cell layout
                return cl
            }
        }
        return null
    }

    private fun manageFolderFeedback(
        targetLayout: CellLayout?,
        targetCell: kotlin.IntArray, distance: Float, dragObject: DropTarget.DragObject
    ) {
        if (distance > mMaxDistanceForFolderCreation) {
            if (mDragMode != DRAG_MODE_NONE) {
                setDragMode(DRAG_MODE_NONE)
            }
            return
        }

        val dragOverView = mDragTargetLayout!!.getChildAt(mTargetCell[0], mTargetCell[1])
        val info = dragObject.dragInfo!!
        val userFolderPending = willCreateUserFolder(info, dragOverView, false)
        if (mDragMode == DRAG_MODE_NONE && userFolderPending &&
            !mFolderCreationAlarm.alarmPending()
        ) {
            val listener = FolderCreationAlarmListener(targetLayout!!, targetCell[0], targetCell[1])

            if (!dragObject.accessibleDrag) {
                mFolderCreationAlarm.setOnAlarmListener(listener)
                mFolderCreationAlarm.setAlarm(FOLDER_CREATION_TIMEOUT.toLong())
            } else {
                listener.onAlarm(mFolderCreationAlarm)
            }

            dragObject.stateAnnouncer?.announce(
                WorkspaceAccessibilityHelper.getDescriptionForDropOver(dragOverView!!, context)
            )
            return
        }

        val willAddToFolder = willAddToExistingUserFolder(info, dragOverView)
        if (willAddToFolder && mDragMode == DRAG_MODE_NONE) {
            val folderIcon = dragOverView as FolderIcon
            mDragOverFolderIcon = folderIcon
            folderIcon.onDragEnter(info)
            targetLayout?.clearDragOutlines()
            setDragMode(DRAG_MODE_ADD_TO_FOLDER)

            dragObject.stateAnnouncer?.announce(
                WorkspaceAccessibilityHelper.getDescriptionForDropOver(dragOverView, context)
            )
            return
        }

        if (mDragMode == DRAG_MODE_ADD_TO_FOLDER && !willAddToFolder) {
            setDragMode(DRAG_MODE_NONE)
        }
        if (mDragMode == DRAG_MODE_CREATE_FOLDER && !userFolderPending) {
            setDragMode(DRAG_MODE_NONE)
        }
    }

    internal inner class FolderCreationAlarmListener(
        @JvmField val layout: CellLayout, @JvmField val cellX: Int, @JvmField val cellY: Int
    ) : OnAlarmListener {

        @JvmField
        val bg = PreviewBackground()

        init {
            val cell = layout.getChildAt(cellX, cellY) as BubbleTextView
            bg.setup(mLauncher, mLauncher, null, cell.measuredWidth, cell.paddingTop)

            // The full preview background should appear behind the icon
            bg.isClipping = false
        }

        override fun onAlarm(alarm: Alarm) {
            mFolderCreateBg = bg
            bg.animateToAccept(layout, cellX, cellY)
            layout.clearDragOutlines()
            setDragMode(DRAG_MODE_CREATE_FOLDER)
        }
    }

    internal inner class ReorderAlarmListener(
        @JvmField val dragViewCenter: FloatArray, @JvmField val minSpanX: Int,
        @JvmField val minSpanY: Int, @JvmField val spanX: Int, @JvmField val spanY: Int,
        @JvmField val dragObject: DropTarget.DragObject, @JvmField val child: View?
    ) : OnAlarmListener {

        override fun onAlarm(alarm: Alarm) {
            val dragTargetLayout = mDragTargetLayout!!
            val resultSpan = kotlin.IntArray(2)
            mTargetCell = findNearestArea(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, dragTargetLayout,
                mTargetCell
            )
            mLastReorderX = mTargetCell[0]
            mLastReorderY = mTargetCell[1]

            mTargetCell = dragTargetLayout.performReorder(
                mDragViewVisualCenter[0].toInt(),
                mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, spanX, spanY,
                child, mTargetCell, resultSpan, CellLayout.MODE_DRAG_OVER
            )

            if (mTargetCell[0] < 0 || mTargetCell[1] < 0) {
                dragTargetLayout.revertTempState()
            } else {
                setDragMode(DRAG_MODE_REORDER)
            }

            val resize = resultSpan[0] != spanX || resultSpan[1] != spanY
            dragTargetLayout.visualizeDropLocation(
                child, mOutlineProvider,
                mTargetCell[0], mTargetCell[1], resultSpan[0], resultSpan[1], resize, dragObject
            )
        }
    }

    override fun getHitRectRelativeToDragLayer(outRect: Rect) {
        // We want the workspace to have the whole area of the display (it will find the correct
        // cell layout to drop to in the existing drag/drop logic.
        mLauncher.dragLayer.getDescendantRectRelativeToSelf(this, outRect)
    }

    /**
     * Drop an item that didn't originate on one of the workspace screens.
     * It may have come from Launcher (e.g. from all apps or customize), or it may have
     * come from another app altogether.
     *
     * NOTE: This can also be called when we are outside of a drag event, when we want
     * to add an item to one of the workspace screens.
     */
    private fun onDropExternal(touchXY: kotlin.IntArray?, cellLayoutIn: CellLayout?, d: DropTarget.DragObject) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_DRAG_TO_WORKSPACE, "Workspace.onDropExternal")
        }
        val cellLayout = cellLayoutIn!!
        val pendingShortcut = d.dragInfo
        if (pendingShortcut is PendingAddShortcutInfo) {
            val si = pendingShortcut.activityInfo.createWorkspaceItemInfo()
            if (si != null) {
                d.dragInfo = si
            }
        }

        var info = d.dragInfo!!
        var spanX = info.spanX
        var spanY = info.spanY
        val dragInfo = mDragInfo
        if (dragInfo != null) {
            spanX = dragInfo.spanX
            spanY = dragInfo.spanY
        }

        val container = if (mLauncher.isHotseatLayout(cellLayout)) {
            LauncherSettings.Favorites.CONTAINER_HOTSEAT
        } else {
            LauncherSettings.Favorites.CONTAINER_DESKTOP
        }
        val screenId = getIdForScreen(cellLayout)
        if (!mLauncher.isHotseatLayout(cellLayout) &&
            screenId != getScreenIdForPageIndex(mCurrentPage) &&
            !mLauncher.isInState(SPRING_LOADED)
        ) {
            snapToPage(getPageIndexForScreenId(screenId))
        }

        if (info is PendingAddItemInfo) {
            val pendingInfo = info

            var findNearestVacantCell = true
            if (pendingInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT) {
                mTargetCell = findNearestArea(
                    touchXY!![0], touchXY[1], spanX, spanY,
                    cellLayout, mTargetCell
                )
                val distance = cellLayout.getDistanceFromCell(
                    mDragViewVisualCenter[0], mDragViewVisualCenter[1], mTargetCell
                )
                if (willCreateUserFolder(d.dragInfo!!, cellLayout, mTargetCell, distance, true) ||
                    willAddToExistingUserFolder(d.dragInfo!!, cellLayout, mTargetCell, distance)
                ) {
                    findNearestVacantCell = false
                }
            }

            val item = d.dragInfo!!
            var updateWidgetSize = false
            if (findNearestVacantCell) {
                var minSpanX = item.spanX
                var minSpanY = item.spanY
                if (item.minSpanX > 0 && item.minSpanY > 0) {
                    minSpanX = item.minSpanX
                    minSpanY = item.minSpanY
                }
                val resultSpan = kotlin.IntArray(2)
                mTargetCell = cellLayout.performReorder(
                    mDragViewVisualCenter[0].toInt(),
                    mDragViewVisualCenter[1].toInt(), minSpanX, minSpanY, info.spanX, info.spanY,
                    null, mTargetCell, resultSpan, CellLayout.MODE_ON_DROP_EXTERNAL
                )

                if (resultSpan[0] != item.spanX || resultSpan[1] != item.spanY) {
                    updateWidgetSize = true
                }
                item.spanX = resultSpan[0]
                item.spanY = resultSpan[1]
            }

            val onAnimationCompleteRunnable = Runnable {
                // Normally removeExtraEmptyScreen is called in Workspace#onDragEnd, but when
                // adding an item that may not be dropped right away (due to a config activity)
                // we defer the removal until the activity returns.
                deferRemoveExtraEmptyScreen()

                // When dragging and dropping from customization tray, we deal with creating
                // widgets/shortcuts/folders in a slightly different way
                mLauncher.addPendingItem(
                    pendingInfo, container, screenId, mTargetCell,
                    item.spanX, item.spanY
                )
            }
            val isWidget = pendingInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET ||
                    pendingInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET

            val finalView: AppWidgetHostView? =
                if (isWidget) (pendingInfo as PendingAddWidgetInfo).boundWidget else null

            if (finalView != null && updateWidgetSize) {
                AppWidgetResizeFrame.updateWidgetSizeRanges(
                    finalView, mLauncher, item.spanX, item.spanY
                )
            }

            var animationStyle = ANIMATE_INTO_POSITION_AND_DISAPPEAR
            if (isWidget && (pendingInfo as PendingAddWidgetInfo).info != null &&
                pendingInfo.getHandler().needsConfigure()
            ) {
                animationStyle = ANIMATE_INTO_POSITION_AND_REMAIN
            }
            animateWidgetDrop(
                info, cellLayout, d.dragView, onAnimationCompleteRunnable,
                animationStyle, finalView, true
            )
        } else {
            // This is for other drag/drop cases, like dragging from All Apps
            mLauncher.stateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())

            val view: View
            when (info.itemType) {
                ITEM_TYPE_APPLICATION, LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT,
                LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT -> {
                    if (info is AppInfo) {
                        // Came from all apps -- make a copy
                        info = info.makeWorkspaceItem()
                        d.dragInfo = info
                    }
                    view = mLauncher.createShortcut(cellLayout, info as WorkspaceItemInfo)
                }
                LauncherSettings.Favorites.ITEM_TYPE_FOLDER -> view = FolderIcon.fromXml(
                    R.layout.folder_icon, mLauncher, cellLayout, info as FolderInfo
                )
                else -> throw IllegalStateException("Unknown item type: " + info.itemType)
            }

            // First we find the cell nearest to point at which the item is
            // dropped, without any consideration to whether there is an item there.
            if (touchXY != null) {
                mTargetCell = findNearestArea(
                    touchXY[0], touchXY[1], spanX, spanY,
                    cellLayout, mTargetCell
                )
                val distance = cellLayout.getDistanceFromCell(
                    mDragViewVisualCenter[0], mDragViewVisualCenter[1], mTargetCell
                )
                if (createUserFolderIfNecessary(
                        view, container, cellLayout, mTargetCell, distance,
                        true, d.dragView
                    )
                ) {
                    return
                }
                if (addToExistingFolderIfNecessary(
                        view, cellLayout, mTargetCell, distance, d,
                        true
                    )
                ) {
                    return
                }
            }

            if (touchXY != null) {
                // when dragging and dropping, just find the closest free spot
                mTargetCell = cellLayout.performReorder(
                    mDragViewVisualCenter[0].toInt(),
                    mDragViewVisualCenter[1].toInt(), 1, 1, 1, 1,
                    null, mTargetCell, null, CellLayout.MODE_ON_DROP_EXTERNAL
                )
            } else {
                cellLayout.findCellForSpan(mTargetCell, 1, 1)
            }
            // Add the item to DB before adding to screen ensures that the container and other
            // values of the info is properly updated.
            mLauncher.modelWriter.addOrMoveItemInDatabase(
                info, container, screenId,
                mTargetCell[0], mTargetCell[1]
            )

            addInScreen(
                view, container, screenId, mTargetCell[0], mTargetCell[1],
                info.spanX, info.spanY
            )
            cellLayout.onDropChild(view)
            cellLayout.shortcutsAndWidgets.measureChild(view)

            val dragView = d.dragView
            if (dragView != null) {
                // We wrap the animation call in the temporary set and reset of the current
                // cellLayout to its final transform -- this means we animate the drag view to
                // the correct final location.
                setFinalTransitionTransform()
                mLauncher.dragLayer.animateViewIntoPosition(dragView, view, this)
                resetTransitionTransform()
            }
        }
    }

    fun createWidgetBitmap(widgetInfo: ItemInfo, layout: View): Bitmap {
        val unScaledSize = estimateItemSize(widgetInfo)
        val visibility = layout.visibility
        layout.visibility = VISIBLE

        val width = MeasureSpec.makeMeasureSpec(unScaledSize[0], MeasureSpec.EXACTLY)
        val height = MeasureSpec.makeMeasureSpec(unScaledSize[1], MeasureSpec.EXACTLY)
        val b = Bitmap.createBitmap(unScaledSize[0], unScaledSize[1], Bitmap.Config.ARGB_8888)
        layout.measure(width, height)
        layout.layout(0, 0, unScaledSize[0], unScaledSize[1])
        layout.draw(Canvas(b))
        layout.visibility = visibility
        return b
    }

    private fun getFinalPositionForDropAnimation(
        loc: kotlin.IntArray, scaleXY: FloatArray,
        dragView: DragView, layout: CellLayout, info: ItemInfo, targetCell: kotlin.IntArray,
        scale: Boolean
    ) {
        // Now we animate the dragView, (ie. the widget or shortcut preview) into its final
        // location and size on the home screen.
        val spanX = info.spanX
        val spanY = info.spanY

        val r = estimateItemPosition(layout, targetCell[0], targetCell[1], spanX, spanY)
        if (info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET) {
            val profile = mLauncher.deviceProfile
            Utilities.shrinkRect(r, profile.appWidgetScale.x, profile.appWidgetScale.y)
        }

        mTempFXY[0] = r.left.toFloat()
        mTempFXY[1] = r.top.toFloat()
        setFinalTransitionTransform()
        val cellLayoutScale =
            mLauncher.dragLayer.getDescendantCoordRelativeToSelf(layout, mTempFXY, true)
        resetTransitionTransform()
        Utilities.roundArray(mTempFXY, loc)

        if (scale) {
            val dragViewScaleX = 1.0f * r.width() / dragView.measuredWidth
            val dragViewScaleY = 1.0f * r.height() / dragView.measuredHeight

            // The animation will scale the dragView about its center, so we need to center about
            // the final location.
            loc[0] = (loc[0] - ((dragView.measuredWidth - cellLayoutScale * r.width()) / 2 -
                    Math.ceil((layout.getUnusedHorizontalSpace() / 2f).toDouble()))).toInt()
            loc[1] = (loc[1] - (dragView.measuredHeight - cellLayoutScale * r.height()) / 2).toInt()
            scaleXY[0] = dragViewScaleX * cellLayoutScale
            scaleXY[1] = dragViewScaleY * cellLayoutScale
        } else {
            // Since we are not cross-fading the dragView, align the drag view to the
            // final cell position.
            val dragScale = dragView.initialScale * cellLayoutScale
            loc[0] = (loc[0] + (dragScale - 1) * dragView.width / 2).toInt()
            loc[1] = (loc[1] + (dragScale - 1) * dragView.height / 2).toInt()
            scaleXY[1] = dragScale
            scaleXY[0] = dragScale

            // If a dragRegion was provided, offset the final position accordingly.
            val dragRegion = dragView.dragRegion
            if (dragRegion != null) {
                loc[0] = (loc[0] + cellLayoutScale * dragRegion.left).toInt()
                loc[1] = (loc[1] + cellLayoutScale * dragRegion.top).toInt()
            }
        }
    }

    fun animateWidgetDrop(
        info: ItemInfo, cellLayout: CellLayout, dragViewIn: DragView?,
        onCompleteRunnable: Runnable?, animationType: Int, finalView: View?,
        external: Boolean
    ) {
        val dragView = dragViewIn!!
        val from = Rect()
        mLauncher.dragLayer.getViewRectRelativeToSelf(dragView, from)

        val finalPos = kotlin.IntArray(2)
        val scaleXY = FloatArray(2)
        val scalePreview = info !is PendingAddShortcutInfo
        getFinalPositionForDropAnimation(
            finalPos, scaleXY, dragView, cellLayout, info, mTargetCell,
            scalePreview
        )

        val res = mLauncher.resources
        val duration = res.getInteger(R.integer.config_dropAnimMaxDuration) - 200

        val isWidget = info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET ||
                info.itemType == LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET
        if ((animationType == ANIMATE_INTO_POSITION_AND_RESIZE || external) && finalView != null) {
            val crossFadeBitmap = createWidgetBitmap(info, finalView)
            dragView.setCrossFadeBitmap(crossFadeBitmap)
            dragView.crossFade((duration * 0.8f).toInt())
        } else if (isWidget && external) {
            val minScale = Math.min(scaleXY[0], scaleXY[1])
            scaleXY[1] = minScale
            scaleXY[0] = minScale
        }

        val dragLayer = mLauncher.dragLayer
        if (animationType == CANCEL_TWO_STAGE_WIDGET_DROP_ANIMATION) {
            mLauncher.dragLayer.animateViewIntoPosition(
                dragView, finalPos, 0f, 0.1f, 0.1f,
                DragLayer.ANIMATION_END_DISAPPEAR, onCompleteRunnable, duration
            )
        } else {
            val endStyle = if (animationType == ANIMATE_INTO_POSITION_AND_REMAIN) {
                DragLayer.ANIMATION_END_REMAIN_VISIBLE
            } else {
                DragLayer.ANIMATION_END_DISAPPEAR
            }

            val onComplete = Runnable {
                finalView?.visibility = VISIBLE
                onCompleteRunnable?.run()
            }
            dragLayer.animateViewIntoPosition(
                dragView, from.left, from.top, finalPos[0],
                finalPos[1], 1f, 1f, 1f, scaleXY[0], scaleXY[1], onComplete, endStyle,
                duration, this
            )
        }
    }

    fun setFinalTransitionTransform() {
        if (isSwitchingState) {
            mCurrentScale = scaleX
            scaleX = mStateTransitionAnimation.finalScale
            scaleY = mStateTransitionAnimation.finalScale
        }
    }

    fun resetTransitionTransform() {
        if (isSwitchingState) {
            scaleX = mCurrentScale
            scaleY = mCurrentScale
        }
    }

    /**
     * Return the current CellInfo describing our current drag; this method exists
     * so that Launcher can sync this object with the correct info when the activity is created/
     * destroyed
     *
     */
    val dragInfo: CellLayout.CellInfo?
        get() = mDragInfo

    /**
     * Calculate the nearest cell where the given object would be dropped.
     *
     * pixelX and pixelY should be in the coordinate system of layout
     */
    internal fun findNearestArea(
        pixelX: Int, pixelY: Int,
        spanX: Int, spanY: Int, layout: CellLayout, recycle: kotlin.IntArray?
    ): kotlin.IntArray {
        return layout.findNearestArea(pixelX, pixelY, spanX, spanY, recycle)
    }

    internal fun setup(dragController: DragController) {
        mSpringLoadedDragController = SpringLoadedDragController(mLauncher)
        mDragController = dragController

        // hardware layers on children are enabled on startup, but should be disabled until
        // needed
        updateChildrenLayersEnabled()
    }

    /**
     * Called at the end of a drag which originated on the workspace.
     */
    override fun onDropCompleted(target: View?, d: DropTarget.DragObject, success: Boolean) {
        val dragInfo = mDragInfo
        if (success) {
            if (target !== this && dragInfo != null) {
                removeWorkspaceItem(dragInfo.cell)
            }
        } else if (dragInfo != null) {
            val cellLayout = mLauncher.getCellLayout(dragInfo.container, dragInfo.screenId)
            if (cellLayout != null) {
                cellLayout.onDropChild(dragInfo.cell)
            } else if (BaseFlags.IS_DOGFOOD_BUILD) {
                throw RuntimeException(
                    "Invalid state: cellLayout == null in " +
                            "Workspace#onDropCompleted. Please file a bug. "
                )
            }
        }
        val cell = getHomescreenIconByItemId(d.originalDragInfo!!.id)
        if (d.cancelled && cell != null) {
            cell.visibility = VISIBLE
        }
        mDragInfo = null
    }

    /**
     * For opposite operation. See [addInScreen].
     */
    fun removeWorkspaceItem(v: View?) {
        val parentCell = getParentCellLayoutForView(v)
        if (parentCell != null) {
            parentCell.removeView(v)
        } else if (BaseFlags.IS_DOGFOOD_BUILD) {
            // When an app is uninstalled using the drop target, we wait until resume to remove
            // the icon. We also remove all the corresponding items from the workspace at
            // {@link Launcher#bindComponentsRemoved}. That call can come before or after
            // {@link Launcher#mOnResumeCallbacks} depending on how busy the worker thread is.
            Log.e(TAG, "mDragInfo.cell has null parent")
        }
        if (v is DropTarget) {
            mDragController!!.removeDropTarget(v)
        }
    }

    /**
     * Removed widget from workspace by appWidgetId
     * @param appWidgetId
     */
    fun removeWidget(appWidgetId: Int) {
        mapOverItems { info, view ->
            if (info is LauncherAppWidgetInfo) {
                if (info.appWidgetId == appWidgetId) {
                    mLauncher.removeItem(view, info, true)
                    return@mapOverItems true
                }
            }
            false
        }
    }

    /**
     * Removes all folder listeners
     */
    fun removeFolderListeners() {
        mapOverItems { _, view ->
            if (view is FolderIcon) {
                view.removeListeners()
            }
            false
        }
    }

    override fun isDropEnabled(): Boolean {
        return true
    }

    override fun dispatchRestoreInstanceState(container: SparseArray<Parcelable>) {
        // We don't dispatch restoreInstanceState to our children using this code path.
        // Some pages will be restored immediately as their items are bound immediately, and
        // others we will need to wait until after their items are bound.
        mSavedStates = container
    }

    fun restoreInstanceStateForChild(child: Int) {
        val savedStates = mSavedStates
        if (savedStates != null) {
            mRestoredPages.add(child)
            val cl = getChildAt(child) as CellLayout?
            cl?.restoreInstanceState(savedStates)
        }
    }

    fun restoreInstanceStateForRemainingPages() {
        val count = childCount
        for (i in 0 until count) {
            if (!mRestoredPages.contains(i)) {
                restoreInstanceStateForChild(i)
            }
        }
        mRestoredPages.clear()
        mSavedStates = null
    }

    override fun scrollLeft(): Boolean {
        var result = false
        if (!mIsSwitchingState && workspaceInScrollableState()) {
            result = super.scrollLeft()
        }
        Folder.getOpen(mLauncher)?.completeDragExit()
        return result
    }

    override fun scrollRight(): Boolean {
        var result = false
        if (!mIsSwitchingState && workspaceInScrollableState()) {
            result = super.scrollRight()
        }
        Folder.getOpen(mLauncher)?.completeDragExit()
        return result
    }

    /**
     * Returns a specific CellLayout
     */
    internal fun getParentCellLayoutForView(v: View?): CellLayout? {
        for (layout in getWorkspaceAndHotseatCellLayouts()) {
            if (layout.shortcutsAndWidgets.indexOfChild(v) > -1) {
                return layout
            }
        }
        return null
    }

    /**
     * Returns a list of all the CellLayouts on the Homescreen.
     */
    private fun getWorkspaceAndHotseatCellLayouts(): Array<CellLayout> {
        val screenCount = childCount
        val layouts = ArrayList<CellLayout>(screenCount + 1)
        for (screen in 0 until screenCount) {
            layouts.add(getChildAt(screen) as CellLayout)
        }
        val hotseat: CellLayout? = mLauncher.hotseat
        if (hotseat != null) {
            layouts.add(hotseat)
        }
        return layouts.toTypedArray()
    }

    /**
     * Similar to [getFirstMatch] but optimized to finding a suitable view for the app close
     * animation.
     *
     * @param packageName The package name of the app to match.
     * @param user The user of the app to match.
     */
    fun getFirstMatchForAppClose(packageName: String?, user: UserHandle?): View? {
        val curPage = currentPage
        val currentPage = getPageAt(curPage) as CellLayout?
        val packageAndUser = ItemOperator { info, _ ->
            info != null && info.targetComponent != null &&
                    TextUtils.equals(info.targetComponent!!.packageName, packageName) &&
                    info.user == user
        }
        val packageAndUserAndApp = ItemOperator { info, view ->
            packageAndUser.evaluate(info, view) && info!!.itemType == ITEM_TYPE_APPLICATION
        }
        val packageAndUserAndAppInFolder = ItemOperator { info, view ->
            if (info is FolderInfo) {
                for (shortcutInfo in info.contents) {
                    if (packageAndUserAndApp.evaluate(shortcutInfo, view)) {
                        return@ItemOperator true
                    }
                }
            }
            false
        }
        // Order: App icons, app in folder. Items in hotseat get returned first.
        return if (ADAPTIVE_ICON_WINDOW_ANIM.get()) {
            getFirstMatch(
                arrayOf(getHotseat(), currentPage),
                packageAndUserAndApp, packageAndUserAndAppInFolder
            )
        } else {
            // Do not use Folder as a criteria, since it'll cause a crash when trying to draw
            // FolderAdaptiveIcon as the background.
            getFirstMatch(arrayOf(getHotseat(), currentPage), packageAndUserAndApp)
        }
    }

    fun getHomescreenIconByItemId(id: Int): View? {
        return getFirstMatch { info, _ -> info != null && info.id == id }
    }

    fun getWidgetForAppWidgetId(appWidgetId: Int): LauncherAppWidgetHostView? {
        return getFirstMatch { info, _ ->
            info is LauncherAppWidgetInfo && info.appWidgetId == appWidgetId
        } as LauncherAppWidgetHostView?
    }

    fun getFirstMatch(operator: ItemOperator): View? {
        var value: View? = null
        mapOverItems { info, v ->
            if (operator.evaluate(info, v)) {
                value = v
                return@mapOverItems true
            }
            false
        }
        return value
    }

    /**
     * @param cellLayouts List of CellLayouts to scan, in order of preference.
     * @param operators List of operators, in order starting from best matching operator.
     * @return
     */
    private fun getFirstMatch(cellLayouts: Array<CellLayout?>, vararg operators: ItemOperator): View? {
        // This array is filled with the first match for each operator.
        val matches = arrayOfNulls<View>(operators.size)
        // For efficiency, the outer loop should be CellLayout.
        for (cellLayout in cellLayouts) {
            mapOverCellLayout(cellLayout) { info, v ->
                for (i in operators.indices) {
                    if (matches[i] == null && operators[i].evaluate(info, v)) {
                        matches[i] = v
                        if (i == 0) {
                            // We can return since this is the best match possible.
                            return@mapOverCellLayout true
                        }
                    }
                }
                false
            }
            if (matches[0] != null) {
                break
            }
        }
        for (match in matches) {
            if (match != null) {
                return match
            }
        }
        return null
    }

    internal fun clearDropTargets() {
        mapOverItems { _, v ->
            if (v is DropTarget) {
                mDragController!!.removeDropTarget(v)
            }
            // not done, process all the shortcuts
            false
        }
    }

    /**
     * Removes items that match the {@param matcher}. When applications are removed
     * as a part of an update, this is called to ensure that other widgets and application
     * shortcuts are not removed.
     */
    fun removeItemsByMatcher(matcher: ItemInfoMatcher) {
        for (layoutParent in getWorkspaceAndHotseatCellLayouts()) {
            val layout: ViewGroup = layoutParent.shortcutsAndWidgets

            val idToViewMap = IntSparseArrayMap<View>()
            val items = ArrayList<ItemInfo>()
            for (j in 0 until layout.childCount) {
                val view = layout.getChildAt(j)
                val item = view.tag
                if (item is ItemInfo) {
                    items.add(item)
                    idToViewMap.put(item.id, view)
                }
            }

            for (itemToRemove in matcher.filterItemInfos(items)) {
                val child = idToViewMap.get(itemToRemove.id)

                if (child != null) {
                    // Note: We can not remove the view directly from CellLayoutChildren as this
                    // does not re-mark the spaces as unoccupied.
                    layoutParent.removeViewInLayout(child)
                    if (child is DropTarget) {
                        mDragController!!.removeDropTarget(child)
                    }
                } else if (itemToRemove.container >= 0) {
                    // The item may belong to a folder.
                    val parent = idToViewMap.get(itemToRemove.container)
                    if (parent is FolderIcon) {
                        val folderInfo = parent.tag as FolderInfo
                        folderInfo.remove(itemToRemove as WorkspaceItemInfo, false)
                        if (parent.folder.isOpen) {
                            parent.folder.close(false /* animate */)
                        }
                    }
                }
            }
        }

        // Strip all the empty screens
        stripEmptyScreens()
    }

    fun interface ItemOperator {
        /**
         * Process the next itemInfo, possibly with side-effect on the next item.
         *
         * @param info info for the shortcut
         * @param view view for the shortcut
         * @return true if done, false to continue the map
         */
        fun evaluate(info: ItemInfo?, view: View): Boolean
    }

    /**
     * Map the operator over the shortcuts and widgets, return the first-non-null value.
     *
     * @param op the operator to map over the shortcuts
     */
    fun mapOverItems(op: ItemOperator) {
        for (layout in getWorkspaceAndHotseatCellLayouts()) {
            if (mapOverCellLayout(layout, op)) {
                return
            }
        }
    }

    private fun mapOverCellLayout(layout: CellLayout?, op: ItemOperator): Boolean {
        // TODO(b/128460496) Potential race condition where layout is not yet loaded
        if (layout == null) {
            return false
        }
        val container = layout.shortcutsAndWidgets
        // map over all the shortcuts on the workspace
        val itemCount = container.childCount
        for (itemIdx in 0 until itemCount) {
            val item = container.getChildAt(itemIdx)
            if (op.evaluate(item.tag as ItemInfo?, item)) {
                return true
            }
        }
        return false
    }

    internal fun updateShortcuts(shortcuts: ArrayList<WorkspaceItemInfo>) {
        val updates = HashSet<WorkspaceItemInfo>(shortcuts)
        val op = ItemOperator { info, v ->
            if (v is BubbleTextView && updates.contains(info)) {
                val si = info as WorkspaceItemInfo
                val oldIcon = v.icon
                val oldPromiseState = oldIcon is PreloadIconDrawable && oldIcon.hasNotCompleted()
                v.applyFromWorkspaceItem(si, si.isPromise != oldPromiseState)
            } else if (info is FolderInfo && v is FolderIcon) {
                v.updatePreviewItems { updates.contains(it) }
            }

            // Iterate all items
            false
        }

        mapOverItems(op)
        Folder.getOpen(mLauncher)?.iterateOverItems(op)
    }

    fun updateNotificationDots(updatedDots: Predicate<PackageUserKey>) {
        val packageUserKey = PackageUserKey(null, null)
        val matcher = Predicate<ItemInfo> { info ->
            !packageUserKey.updateFromItemInfo(info) || updatedDots.test(packageUserKey)
        }

        val op = ItemOperator { info, v ->
            if (info is WorkspaceItemInfo && v is BubbleTextView) {
                if (matcher.test(info)) {
                    v.applyDotState(info, true /* animate */)
                }
            } else if (info is FolderInfo && v is FolderIcon) {
                if (info.contents.stream().anyMatch(matcher)) {
                    val folderDotInfo = FolderDotInfo()
                    for (si in info.contents) {
                        folderDotInfo.addDotInfo(mLauncher.getDotInfoForItem(si))
                    }
                    v.setDotInfo(folderDotInfo)
                }
            }

            // process all the shortcuts
            false
        }

        mapOverItems(op)
        Folder.getOpen(mLauncher)?.iterateOverItems(op)
    }

    fun removeAbandonedPromise(packageName: String, user: UserHandle) {
        val packages = HashSet<String>(1)
        packages.add(packageName)
        val matcher = ItemInfoMatcher.ofPackages(packages, user)
        mLauncher.modelWriter.deleteItemsFromDatabase(matcher)
        removeItemsByMatcher(matcher)
    }

    fun updateRestoreItems(updates: HashSet<ItemInfo>) {
        val op = ItemOperator { info, v ->
            if (info is WorkspaceItemInfo && v is BubbleTextView && updates.contains(info)) {
                v.applyPromiseState(false /* promiseStateChanged */)
            } else if (v is PendingAppWidgetHostView && info is LauncherAppWidgetInfo &&
                updates.contains(info)
            ) {
                v.applyState()
            } else if (v is FolderIcon && info is FolderInfo) {
                v.updatePreviewItems { updates.contains(it) }
            }
            // process all the shortcuts
            false
        }

        mapOverItems(op)
        Folder.getOpen(mLauncher)?.iterateOverItems(op)
    }

    fun widgetsRestored(changedInfo: ArrayList<LauncherAppWidgetInfo>) {
        if (!changedInfo.isEmpty()) {
            val widgetRefresh = DeferredWidgetRefresh(changedInfo, mLauncher.appWidgetHost)

            val item = changedInfo[0]
            val widgetInfo: AppWidgetProviderInfo? =
                if (item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_ID_NOT_VALID)) {
                    AppWidgetManagerCompat.getInstance(mLauncher)
                        .findProvider(item.providerName!!, item.user)
                } else {
                    AppWidgetManagerCompat.getInstance(mLauncher)
                        .getLauncherAppWidgetInfo(item.appWidgetId)
                }

            if (widgetInfo != null) {
                // Re-inflate the widgets which have changed status
                widgetRefresh.run()
            } else {
                // widgetRefresh will automatically run when the packages are updated.
                // For now just update the progress bars
                mapOverItems { info, view ->
                    if (view is PendingAppWidgetHostView && changedInfo.contains(info)) {
                        (info as LauncherAppWidgetInfo).installProgress = 100
                        view.applyState()
                    }
                    // process all the shortcuts
                    false
                }
            }
        }
    }

    val isOverlayShown: Boolean
        get() = mOverlayShown

    internal fun moveToDefaultScreen() {
        val page = DEFAULT_PAGE
        if (!workspaceInModalState() && nextPage != page) {
            snapToPage(page)
        }
        getChildAt(page)?.requestFocus()
    }

    override fun getExpectedHeight(): Int {
        return if (measuredHeight <= 0 || !mIsLayoutValid) {
            mLauncher.deviceProfile.heightPx
        } else {
            measuredHeight
        }
    }

    override fun getExpectedWidth(): Int {
        return if (measuredWidth <= 0 || !mIsLayoutValid) {
            mLauncher.deviceProfile.widthPx
        } else {
            measuredWidth
        }
    }

    override fun canAnnouncePageDescription(): Boolean {
        // Disable announcements while overscrolling potentially to overlay screen because if we end
        // up on the overlay screen, it will take care of announcing itself.
        return mOverlayTranslation.compareTo(0f) == 0
    }

    override fun getCurrentPageDescription(): String {
        val page = if (mNextPage != INVALID_PAGE) mNextPage else mCurrentPage
        return getPageDescription(page)
    }

    private fun getPageDescription(page: Int): String {
        var nScreens = childCount
        val extraScreenId = mScreenOrder.indexOf(EXTRA_EMPTY_SCREEN_ID)
        if (extraScreenId >= 0 && nScreens > 1) {
            if (page == extraScreenId) {
                return context.getString(R.string.workspace_new_page)
            }
            nScreens--
        }
        if (nScreens == 0) {
            // When the workspace is not loaded, we do not know how many screen will be bound.
            return context.getString(R.string.all_apps_home_button_label)
        }
        return context.getString(R.string.workspace_scroll_format, page + 1, nScreens)
    }

    /**
     * Used as a workaround to ensure that the AppWidgetService receives the
     * PACKAGE_ADDED broadcast before updating widgets.
     */
    private inner class DeferredWidgetRefresh(
        private val mInfos: ArrayList<LauncherAppWidgetInfo>,
        private val mHost: LauncherAppWidgetHost
    ) : Runnable, ProviderChangedListener {
        private val mHandler: Handler = mLauncher.mHandler

        private var mRefreshPending = true

        init {
            mHost.addProviderChangeListener(this)
            // Force refresh after 10 seconds, if we don't get the provider changed event.
            // This could happen when the provider is no longer available in the app.
            val msg = Message.obtain(mHandler, this)
            msg.obj = DeferredWidgetRefresh::class.java
            mHandler.sendMessageDelayed(msg, 10000)
        }

        override fun run() {
            mHost.removeProviderChangeListener(this)
            mHandler.removeCallbacks(this)

            if (!mRefreshPending) {
                return
            }

            mRefreshPending = false

            val views = ArrayList<PendingAppWidgetHostView>(mInfos.size)
            mapOverItems { info, view ->
                if (view is PendingAppWidgetHostView && mInfos.contains(info)) {
                    views.add(view)
                }
                // process all children
                false
            }
            for (view in views) {
                view.reInflate()
            }
        }

        override fun notifyWidgetProvidersChanged() {
            run()
        }
    }

    private inner class StateTransitionListener(private val mToState: LauncherState) :
        AnimatorListenerAdapter(), AnimatorUpdateListener {

        override fun onAnimationUpdate(anim: ValueAnimator) {
            mTransitionProgress = anim.animatedFraction
        }

        override fun onAnimationStart(animation: Animator) {
            onStartStateTransition(mToState)
        }

        override fun onAnimationEnd(animation: Animator) {
            onEndStateTransition()
        }
    }

    companion object {
        /** The value that [mTransitionProgress] must be greater than for
         * [transitionStateShouldAllowDrop] to return true.  */
        private const val ALLOW_DROP_TRANSITION_PROGRESS = 0.25f

        /** The value that [mTransitionProgress] must be greater than for
         * [isFinishedSwitchingState] to return true.  */
        private const val FINISHED_SWITCHING_STATE_TRANSITION_PROGRESS = 0.5f

        private const val ENFORCE_DRAG_EVENT_ORDER = false

        private const val SNAP_OFF_EMPTY_SCREEN_DURATION = 400
        private const val FADE_EMPTY_SCREEN_DURATION = 150

        private const val ADJACENT_SCREEN_DROP_DURATION = 300

        private const val DEFAULT_PAGE = 0

        const val TAG = WorkspaceLayoutManager.TAG
        const val EXTRA_EMPTY_SCREEN_ID = WorkspaceLayoutManager.EXTRA_EMPTY_SCREEN_ID
        const val FIRST_SCREEN_ID = WorkspaceLayoutManager.FIRST_SCREEN_ID

        // Variables relating to the creation of user folders by hovering shortcuts over shortcuts
        private const val FOLDER_CREATION_TIMEOUT = 0
        const val REORDER_TIMEOUT = 650

        internal const val START_DAMPING_TOUCH_SLOP_ANGLE = Math.PI.toFloat() / 6
        internal const val MAX_SWIPE_ANGLE = Math.PI.toFloat() / 3
        internal const val TOUCH_SLOP_DAMPING_FACTOR = 4f

        // Relating to the animation of items being dropped externally
        const val ANIMATE_INTO_POSITION_AND_DISAPPEAR = 0
        const val ANIMATE_INTO_POSITION_AND_REMAIN = 1
        const val ANIMATE_INTO_POSITION_AND_RESIZE = 2
        const val COMPLETE_TWO_STAGE_WIDGET_DROP_ANIMATION = 3
        const val CANCEL_TWO_STAGE_WIDGET_DROP_ANIMATION = 4

        // Related to dragging, folder creation and reordering
        private const val DRAG_MODE_NONE = 0
        private const val DRAG_MODE_CREATE_FOLDER = 1
        private const val DRAG_MODE_ADD_TO_FOLDER = 2
        private const val DRAG_MODE_REORDER = 3
    }
}
