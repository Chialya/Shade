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
package com.android.launcher3.folder

import amirz.shade.customization.DotColorPref
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.Property
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewDebug
import android.view.ViewGroup
import android.widget.FrameLayout
import com.android.launcher3.Alarm
import com.android.launcher3.AppInfo
import com.android.launcher3.BubbleTextView
import com.android.launcher3.CellLayout
import com.android.launcher3.CheckLongPressHelper
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.FolderInfo
import com.android.launcher3.FolderInfo.FolderListener
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings
import com.android.launcher3.OnAlarmListener
import com.android.launcher3.R
import com.android.launcher3.SimpleOnStylusPressListener
import com.android.launcher3.StylusEventHelper
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.dot.FolderDotInfo
import com.android.launcher3.dragndrop.BaseItemDragListener
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.MAX_NUM_ITEMS_IN_PREVIEW
import com.android.launcher3.icons.DotRenderer
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.util.Executors
import com.android.launcher3.views.IconLabelDotView
import com.android.launcher3.widget.PendingAddShortcutInfo
import java.util.function.Predicate

/**
 * An icon that can appear on in the workspace representing an [Folder].
 */
open class FolderIcon : FrameLayout, FolderListener, IconLabelDotView {

    lateinit var mLauncher: Launcher
    lateinit var mFolder: Folder
    private lateinit var mInfo: FolderInfo

    private lateinit var mLongPressHelper: CheckLongPressHelper
    private lateinit var mStylusEventHelper: StylusEventHelper

    lateinit var mFolderName: BubbleTextView

    @JvmField
    var mBackground = PreviewBackground()
    private var mBackgroundIsVisible = true

    lateinit var mPreviewVerifier: FolderGridOrganizer
    lateinit var mPreviewLayoutRule: ClippedFolderIconLayoutRule
    lateinit var previewItemManager: PreviewItemManager
        private set
    private var mTmpParams = PreviewItemDrawingParams(0f, 0f, 0f, 0f)
    private val mCurrentPreviewItems: MutableList<WorkspaceItemInfo> = ArrayList()

    @JvmField
    var mAnimating = false

    private var mSlop = 0f

    private val mOpenAlarm = Alarm()

    private var mForceHideDot = false
    @ViewDebug.ExportedProperty(category = "launcher", deepExport = true)
    private var mDotInfo: FolderDotInfo? = FolderDotInfo()
    private var mDotRenderer: DotRenderer? = null
    @ViewDebug.ExportedProperty(category = "launcher", deepExport = true)
    private lateinit var mDotParams: DotRenderer.DrawParams
    private var mDotScale = 0f
    private var mDotScaleAnim: Animator? = null

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    constructor(context: Context) : super(context) {
        init()
    }

    private fun init() {
        mLongPressHelper = CheckLongPressHelper(this)
        mStylusEventHelper = StylusEventHelper(SimpleOnStylusPressListener(this), this)
        mPreviewLayoutRule = ClippedFolderIconLayoutRule()
        mSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        previewItemManager = PreviewItemManager(this)
        mDotParams = DotRenderer.DrawParams()
    }

    fun animateBgShadowAndStroke() {
        mBackground.fadeInBackgroundShadow()
        mBackground.animateBackgroundStroke()
    }

    val folderName: BubbleTextView
        get() = mFolderName

    fun getPreviewBounds(outBounds: Rect) {
        previewItemManager.recomputePreviewDrawingParams()
        mBackground.getBounds(outBounds)
    }

    val backgroundStrokeWidth: Float
        get() = mBackground.strokeWidth

    val folder: Folder
        get() = mFolder

    private fun setFolder(folder: Folder) {
        mFolder = folder
        mPreviewVerifier = FolderGridOrganizer(mLauncher.deviceProfile.inv)
        mPreviewVerifier.setFolderInfo(mFolder.info)
        updatePreviewItems(false)
    }

    private fun willAcceptItem(item: ItemInfo): Boolean {
        val itemType = item.itemType
        return ((itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION ||
                itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT ||
                itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT) &&
                item !== mInfo && !mFolder.isOpen)
    }

    fun acceptDrop(dragInfo: ItemInfo): Boolean {
        return !mFolder.isDestroyed && willAcceptItem(dragInfo)
    }

    fun addItem(item: WorkspaceItemInfo) {
        mInfo.add(item, true)
    }

    fun removeItem(item: WorkspaceItemInfo, animate: Boolean) {
        mInfo.remove(item, animate)
    }

    fun onDragEnter(dragInfo: ItemInfo) {
        if (mFolder.isDestroyed || !willAcceptItem(dragInfo)) return
        val lp = layoutParams as CellLayout.LayoutParams
        val cl = parent.parent as CellLayout

        mBackground.animateToAccept(cl, lp.cellX, lp.cellY)
        mOpenAlarm.setOnAlarmListener(mOnOpenListener)
        if (SPRING_LOADING_ENABLED &&
            (dragInfo is AppInfo
                    || dragInfo is WorkspaceItemInfo
                    || dragInfo is PendingAddShortcutInfo)) {
            mOpenAlarm.setAlarm(ON_OPEN_DELAY.toLong())
        }
    }

    @JvmField
    var mOnOpenListener: OnAlarmListener = OnAlarmListener { mFolder.beginExternalDrag() }

    fun prepareCreateAnimation(destView: View): Drawable {
        return previewItemManager.prepareCreateAnimation(destView)
    }

    fun performCreateAnimation(
        destInfo: WorkspaceItemInfo, destView: View,
        srcInfo: WorkspaceItemInfo, srcView: DragView?, dstRect: Rect?,
        scaleRelativeToDragLayer: Float
    ) {
        prepareCreateAnimation(destView)
        addItem(destInfo)
        // This will animate the first item from it's position as an icon into its
        // position as the first item in the preview
        previewItemManager.createFirstItemAnimation(false /* reverse */, null)
            .start()

        // This will animate the dragView (srcView) into the new folder
        onDrop(
            srcInfo, srcView, dstRect, scaleRelativeToDragLayer, 1,
            false /* itemReturnedOnFailedDrop */
        )
    }

    fun performDestroyAnimation(onCompleteRunnable: Runnable?) {
        // This will animate the final item in the preview to be full size.
        previewItemManager.createFirstItemAnimation(true /* reverse */, onCompleteRunnable)
            .start()
    }

    fun onDragExit() {
        mBackground.animateToRest()
        mOpenAlarm.cancelAlarm()
    }

    private fun onDrop(
        item: WorkspaceItemInfo, animateView: DragView?, finalRect: Rect?,
        scaleRelativeToDragLayer: Float, index: Int, itemReturnedOnFailedDrop: Boolean
    ) {
        var scaleRelative = scaleRelativeToDragLayer
        var idx = index
        item.cellX = -1
        item.cellY = -1

        // Typically, the animateView corresponds to the DragView; however, if this is being done
        // after a configuration activity (ie. for a Shortcut being dragged from AllApps) we
        // will not have a view to animate
        if (animateView != null) {
            val dragLayer = mLauncher.dragLayer
            val from = Rect()
            dragLayer.getViewRectRelativeToSelf(animateView, from)
            var to = finalRect
            if (to == null) {
                to = Rect()
                val workspace = mLauncher.workspace
                // Set cellLayout and this to it's final state to compute final animation locations
                workspace.setFinalTransitionTransform()
                val scaleX = scaleX
                val scaleY = scaleY
                setScaleX(1.0f)
                setScaleY(1.0f)
                scaleRelative = dragLayer.getDescendantRectRelativeToSelf(this, to)
                // Finished computing final animation locations, restore current state
                setScaleX(scaleX)
                setScaleY(scaleY)
                workspace.resetTransitionTransform()
            }

            val numItemsInPreview = Math.min(MAX_NUM_ITEMS_IN_PREVIEW, idx + 1)
            var itemAdded = false
            if (itemReturnedOnFailedDrop || idx >= MAX_NUM_ITEMS_IN_PREVIEW) {
                val oldPreviewItems: List<WorkspaceItemInfo> = ArrayList(mCurrentPreviewItems)
                mInfo.add(item, idx, false)
                mCurrentPreviewItems.clear()
                mCurrentPreviewItems.addAll(getPreviewItemsOnPage(0))

                if (oldPreviewItems != mCurrentPreviewItems) {
                    val newIndex = mCurrentPreviewItems.indexOf(item)
                    if (newIndex >= 0) {
                        // If the item dropped is going to be in the preview, we update the
                        // index here to reflect its position in the preview.
                        idx = newIndex
                    }

                    previewItemManager.hidePreviewItem(idx, true)
                    previewItemManager.onDrop(oldPreviewItems, mCurrentPreviewItems, item)
                    itemAdded = true
                } else {
                    removeItem(item, false)
                }
            }

            if (!itemAdded) {
                mInfo.add(item, idx, true)
            }

            val center = IntArray(2)
            val scale = getLocalCenterForIndex(idx, numItemsInPreview, center)
            center[0] = Math.round(scaleRelative * center[0])
            center[1] = Math.round(scaleRelative * center[1])

            to.offset(
                center[0] - animateView.measuredWidth / 2,
                center[1] - animateView.measuredHeight / 2
            )

            val finalAlpha = if (idx < MAX_NUM_ITEMS_IN_PREVIEW) 0.5f else 0f

            val finalScale = scale * scaleRelative
            dragLayer.animateView(
                animateView, from, to, finalAlpha,
                1f, 1f, finalScale, finalScale, DROP_IN_ANIMATION_DURATION,
                Interpolators.DEACCEL_2, Interpolators.ACCEL_2,
                null, DragLayer.ANIMATION_END_DISAPPEAR, null
            )

            mFolder.hideItem(item)

            if (!itemAdded) previewItemManager.hidePreviewItem(idx, true)
            val finalIndex = idx

            val suggestedNameOut = arrayOfNulls<CharSequence>(1)
            if (BaseFlags.FOLDER_NAME_SUGGEST.get()) {
                Executors.UI_HELPER_EXECUTOR.post {
                    mLauncher.folderNameProvider
                        .getSuggestedFolderName(context, mInfo.contents, suggestedNameOut)
                }
            }
            postDelayed({
                previewItemManager.hidePreviewItem(finalIndex, false)
                mFolder.showItem(item)
                invalidate()
                mFolder.showSuggestedTitle(suggestedNameOut[0])
            }, DROP_IN_ANIMATION_DURATION.toLong())
        } else {
            addItem(item)
        }
    }

    fun onDrop(d: DragObject, itemReturnedOnFailedDrop: Boolean) {
        val item: WorkspaceItemInfo = if (d.dragInfo is AppInfo) {
            // Came from all apps -- make a copy
            (d.dragInfo as AppInfo).makeWorkspaceItem()
        } else if (d.dragSource is BaseItemDragListener) {
            // Came from a different window -- make a copy
            WorkspaceItemInfo(d.dragInfo as WorkspaceItemInfo)
        } else {
            d.dragInfo as WorkspaceItemInfo
        }
        mFolder.notifyDrop()
        onDrop(
            item, d.dragView, null, 1.0f,
            if (itemReturnedOnFailedDrop) item.rank else mInfo.contents.size,
            itemReturnedOnFailedDrop
        )
    }

    fun setDotInfo(dotInfo: FolderDotInfo) {
        updateDotScale(mDotInfo!!.hasDot(), dotInfo.hasDot())
        mDotInfo = dotInfo
    }

    val layoutRule: ClippedFolderIconLayoutRule
        get() = mPreviewLayoutRule

    override fun setForceHideDot(forceHideDot: Boolean) {
        if (mForceHideDot == forceHideDot) {
            return
        }
        mForceHideDot = forceHideDot

        if (forceHideDot) {
            invalidate()
        } else if (hasDot()) {
            animateDotScale(0f, 1f)
        }
    }

    /**
     * Sets mDotScale to 1 or 0, animating if wasDotted or isDotted is false
     * (the dot is being added or removed).
     */
    private fun updateDotScale(wasDotted: Boolean, isDotted: Boolean) {
        val newDotScale = if (isDotted) 1f else 0f
        // Animate when a dot is first added or when it is removed.
        if ((wasDotted xor isDotted) && isShown) {
            animateDotScale(newDotScale)
        } else {
            cancelDotScaleAnim()
            mDotScale = newDotScale
            invalidate()
        }
    }

    private fun cancelDotScaleAnim() {
        mDotScaleAnim?.cancel()
    }

    fun animateDotScale(vararg dotScales: Float) {
        cancelDotScaleAnim()
        val anim = ObjectAnimator.ofFloat(this, DOT_SCALE_PROPERTY, *dotScales)
        mDotScaleAnim = anim
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mDotScaleAnim = null
            }
        })
        anim.start()
    }

    fun hasDot(): Boolean = mDotInfo != null && mDotInfo!!.hasDot()

    private fun getLocalCenterForIndex(index: Int, curNumItems: Int, center: IntArray): Float {
        mTmpParams = previewItemManager.computePreviewItemDrawingParams(
            Math.min(MAX_NUM_ITEMS_IN_PREVIEW, index), curNumItems, mTmpParams
        )

        mTmpParams.transX += mBackground.basePreviewOffsetX
        mTmpParams.transY += mBackground.basePreviewOffsetY

        val intrinsicIconSize = previewItemManager.intrinsicIconSize
        val offsetX = mTmpParams.transX + (mTmpParams.scale * intrinsicIconSize) / 2
        val offsetY = mTmpParams.transY + (mTmpParams.scale * intrinsicIconSize) / 2

        center[0] = Math.round(offsetX)
        center[1] = Math.round(offsetY)
        return mTmpParams.scale
    }

    var folderBackground: PreviewBackground
        get() = mBackground
        set(bg) {
            mBackground = bg
            mBackground.setInvalidateDelegate(this)
        }

    override fun setIconVisible(visible: Boolean) {
        mBackgroundIsVisible = visible
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        if (!mBackgroundIsVisible) return

        previewItemManager.recomputePreviewDrawingParams()

        if (!mBackground.drawingDelegated()) {
            mBackground.drawBackground(canvas)
        }

        if (mCurrentPreviewItems.isEmpty() && !mAnimating) return

        val saveCount = canvas.save()
        canvas.clipPath(mBackground.clipPath)
        previewItemManager.draw(canvas)
        canvas.restoreToCount(saveCount)

        if (!mBackground.drawingDelegated()) {
            mBackground.drawBackgroundStroke(canvas)
        }

        drawDot(canvas)
    }

    fun drawDot(canvas: Canvas) {
        if (!mForceHideDot && ((mDotInfo != null && mDotInfo!!.hasDot()) || mDotScale > 0)) {
            val iconBounds = mDotParams.iconBounds
            BubbleTextView.getIconBounds(
                this, iconBounds,
                mLauncher.wallpaperDeviceProfile.iconSizePx
            )
            val iconScale = mBackground.previewSize.toFloat() / iconBounds.width()
            Utilities.scaleRectAboutCenter(iconBounds, iconScale)

            // If we are animating to the accepting state, animate the dot out.
            mDotParams.scale = Math.max(0f, mDotScale - mBackground.scaleProgress)
            mDotParams.color = DotColorPref.override(context) ?: mBackground.dotColor
            mDotRenderer!!.draw(canvas, mDotParams)
        }
    }

    var textVisible: Boolean
        get() = mFolderName.visibility == VISIBLE
        set(visible) {
            if (visible) {
                mFolderName.visibility = VISIBLE
            } else {
                mFolderName.visibility = INVISIBLE
            }
        }

    /**
     * Returns the list of items which should be visible in the preview
     */
    fun getPreviewItemsOnPage(page: Int): List<WorkspaceItemInfo> {
        return mPreviewVerifier.setFolderInfo(mInfo).previewItemsForPage(page, mInfo.contents)
    }

    override fun verifyDrawable(who: Drawable): Boolean {
        return previewItemManager.verifyDrawable(who) || super.verifyDrawable(who)
    }

    override fun onItemsChanged(animate: Boolean) {
        updatePreviewItems(animate)
        invalidate()
        requestLayout()
    }

    private fun updatePreviewItems(animate: Boolean) {
        previewItemManager.updatePreviewItems(animate)
        mCurrentPreviewItems.clear()
        mCurrentPreviewItems.addAll(getPreviewItemsOnPage(0))
    }

    /**
     * Updates the preview items which match the provided condition
     */
    fun updatePreviewItems(itemCheck: Predicate<WorkspaceItemInfo>) {
        previewItemManager.updatePreviewItems(itemCheck)
    }

    override fun onAdd(item: WorkspaceItemInfo, rank: Int) {
        val wasDotted = mDotInfo!!.hasDot()
        mDotInfo!!.addDotInfo(mLauncher.getDotInfoForItem(item))
        val isDotted = mDotInfo!!.hasDot()
        updateDotScale(wasDotted, isDotted)
        invalidate()
        requestLayout()
    }

    override fun onRemove(item: WorkspaceItemInfo) {
        val wasDotted = mDotInfo!!.hasDot()
        mDotInfo!!.subtractDotInfo(mLauncher.getDotInfoForItem(item))
        val isDotted = mDotInfo!!.hasDot()
        updateDotScale(wasDotted, isDotted)
        invalidate()
        requestLayout()
    }

    fun onTitleChanged(title: CharSequence?) {
        mFolderName.text = title
        contentDescription = context.getString(R.string.folder_name_format, title)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Call the superclass onTouchEvent first, because sometimes it changes the state to
        // isPressed() on an ACTION_UP
        val result = super.onTouchEvent(event)

        // Check for a stylus button press, if it occurs cancel any long press checks.
        if (mStylusEventHelper.onMotionEvent(event)) {
            mLongPressHelper.cancelLongPress()
            return true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN -> mLongPressHelper.postCheckForLongPress()
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> mLongPressHelper.cancelLongPress()
            MotionEvent.ACTION_MOVE -> if (!Utilities.pointInView(this, event.x, event.y, mSlop)) {
                mLongPressHelper.cancelLongPress()
            }
        }
        return result
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        mLongPressHelper.cancelLongPress()
    }

    fun removeListeners() {
        mInfo.removeListener(this)
        mInfo.removeListener(mFolder)
    }

    fun clearLeaveBehindIfExists() {
        (layoutParams as CellLayout.LayoutParams).canReorder = true
        if (mInfo.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
            val cl = parent.parent as CellLayout
            cl.clearFolderLeaveBehind()
        }
    }

    fun drawLeaveBehindIfExists() {
        val lp = layoutParams as CellLayout.LayoutParams
        // While the folder is open, the position of the icon cannot change.
        lp.canReorder = false
        if (mInfo.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
            val cl = parent.parent as CellLayout
            cl.setFolderLeaveBehindCell(lp.cellX, lp.cellY)
        }
    }

    fun onFolderClose(currentPage: Int) {
        previewItemManager.onFolderClose(currentPage)
    }

    companion object {
        const val DROP_IN_ANIMATION_DURATION = 400

        // Flag whether the folder should open itself when an item is dragged over is enabled.
        const val SPRING_LOADING_ENABLED = true

        // Delay when drag enters until the folder opens, in miliseconds.
        private const val ON_OPEN_DELAY = 800

        private val DOT_SCALE_PROPERTY: Property<FolderIcon, Float> =
            object : Property<FolderIcon, Float>(java.lang.Float.TYPE, "dotScale") {
                override fun get(folderIcon: FolderIcon): Float = folderIcon.mDotScale

                override fun set(folderIcon: FolderIcon, value: Float) {
                    folderIcon.mDotScale = value
                    folderIcon.invalidate()
                }
            }

        @JvmStatic
        fun fromXml(
            resId: Int, launcher: Launcher, group: ViewGroup,
            folderInfo: FolderInfo
        ): FolderIcon {
            val error = PreviewItemManager.INITIAL_ITEM_ANIMATION_DURATION >= DROP_IN_ANIMATION_DURATION
            if (error) {
                throw IllegalStateException(
                    "DROP_IN_ANIMATION_DURATION must be greater than " +
                            "INITIAL_ITEM_ANIMATION_DURATION, as sequencing of adding first two items " +
                            "is dependent on this"
                )
            }

            val grid = launcher.wallpaperDeviceProfile
            val icon = LayoutInflater.from(group.context)
                .inflate(resId, group, false) as FolderIcon

            icon.clipToPadding = false
            icon.mFolderName = icon.findViewById(R.id.folder_icon_name)
            icon.mFolderName.text = folderInfo.title
            icon.mFolderName.compoundDrawablePadding = 0
            val lp = icon.mFolderName.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = grid.iconSizePx + grid.iconDrawablePaddingPx

            icon.tag = folderInfo
            icon.setOnClickListener(ItemClickHandler.INSTANCE)
            icon.mInfo = folderInfo
            icon.mLauncher = launcher
            icon.mDotRenderer = grid.mDotRendererWorkSpace
            icon.contentDescription =
                launcher.getString(R.string.folder_name_format, folderInfo.title)
            val folder = Folder.fromXml(launcher)
            folder.setDragController(launcher.dragController)
            folder.setFolderIcon(icon)
            folder.bind(folderInfo)
            icon.setFolder(folder)
            icon.accessibilityDelegate = launcher.accessibilityDelegate

            folderInfo.addListener(icon)

            icon.onFocusChangeListener = launcher.mFocusHandler
            return icon
        }
    }
}
