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

import amirz.shade.customization.LabelPrefs
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.util.DisplayMetrics
import android.view.Surface
import com.android.launcher3.CellLayout.ContainerType
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.icons.DotRenderer
import com.android.launcher3.icons.IconNormalizer
import com.android.launcher3.util.DefaultDisplay

open class DeviceProfile(
    context: Context, @JvmField val inv: InvariantDeviceProfile,
    originalIDP: InvariantDeviceProfile?, minSize: Point, maxSize: Point,
    width: Int, height: Int, @JvmField val isLandscape: Boolean,
    @JvmField val isMultiWindowMode: Boolean
) {

    // IDP with no grid override values.
    private val originalIdp: InvariantDeviceProfile? = inv

    // Anzeige der App-Namen (Einstellungen): Startbildschirm-Namen aus, Schublade zweizeilig.
    private val showHomeLabels: Boolean = LabelPrefs.homeLabels(context)
    private val drawerTwoLines: Boolean = LabelPrefs.drawerTwoLines(context)

    // Device properties
    @JvmField val isTablet: Boolean
    @JvmField val isLargeTablet: Boolean
    @JvmField val isPhone: Boolean
    @JvmField val transposeLayoutWithOrientation: Boolean

    @JvmField val widthPx: Int = width
    @JvmField val heightPx: Int = height
    @JvmField val availableWidthPx: Int
    @JvmField val availableHeightPx: Int

    @JvmField val aspectRatio: Float

    // Workspace
    @JvmField val desiredWorkspaceLeftRightMarginPx: Int
    @JvmField val cellLayoutPaddingLeftRightPx: Int
    @JvmField val cellLayoutBottomPaddingPx: Int
    @JvmField val edgeMarginPx: Int
    @JvmField var workspaceSpringLoadShrinkFactor = 0f
    @JvmField val workspaceSpringLoadedBottomSpace: Int

    // Drag handle
    @JvmField val verticalDragHandleSizePx: Int
    private val verticalDragHandleOverlapWorkspace: Int

    // Workspace icons
    @JvmField var iconSizePx = 0
    @JvmField var iconTextSizePx = 0
    @JvmField var iconDrawablePaddingPx = 0
    @JvmField var iconDrawablePaddingOriginalPx = 0

    @JvmField var cellWidthPx = 0
    @JvmField var cellHeightPx = 0
    @JvmField var workspaceCellPaddingXPx = 0

    // Folder
    @JvmField var folderIconSizePx = 0
    @JvmField var folderIconOffsetYPx = 0

    // Folder cell
    @JvmField var folderCellWidthPx = 0
    @JvmField var folderCellHeightPx = 0

    // Folder child
    @JvmField var folderChildIconSizePx = 0
    @JvmField var folderChildTextSizePx = 0
    @JvmField var folderChildDrawablePaddingPx = 0

    // Hotseat
    @JvmField var hotseatCellHeightPx = 0

    // In portrait: size = height, in landscape: size = width
    @JvmField var hotseatBarSizePx = 0
    @JvmField var hotseatBarTopPaddingPx = 0
    @JvmField var hotseatBarBottomPaddingPx = 0

    // Start is the side next to the nav bar, end is the side next to the workspace
    @JvmField val hotseatBarSidePaddingStartPx: Int
    @JvmField val hotseatBarSidePaddingEndPx: Int

    // All apps
    @JvmField var allAppsCellHeightPx = 0
    @JvmField var allAppsCellWidthPx = 0
    @JvmField var allAppsIconSizePx = 0
    @JvmField var allAppsIconDrawablePaddingPx = 0
    @JvmField var allAppsIconTextSizePx = 0f

    // Widgets
    @JvmField val appWidgetScale = PointF(1.0f, 1.0f)

    // Drop Target
    @JvmField var dropTargetBarSizePx = 0

    // Insets
    private val mInsets = Rect()
    @JvmField val workspacePadding = Rect()
    private val mHotseatPadding = Rect()

    // When true, nav bar is on the left side of the screen.
    private var mIsSeascape = false

    // Notification dots
    @JvmField var mDotRendererWorkSpace: DotRenderer
    @JvmField var mDotRendererAllApps: DotRenderer

    init {
        // Determine sizes.
        if (isLandscape) {
            availableWidthPx = maxSize.x
            availableHeightPx = minSize.y
        } else {
            availableWidthPx = minSize.x
            availableHeightPx = maxSize.y
        }

        var res = context.resources
        val dm = res.displayMetrics

        // Constants from resources
        isTablet = res.getBoolean(R.bool.is_tablet)
        isLargeTablet = res.getBoolean(R.bool.is_large_tablet)
        isPhone = !isTablet && !isLargeTablet
        aspectRatio = Math.max(widthPx, heightPx).toFloat() / Math.min(widthPx, heightPx)
        val isTallDevice = java.lang.Float.compare(aspectRatio, TALL_DEVICE_ASPECT_RATIO_THRESHOLD) >= 0

        // Some more constants
        transposeLayoutWithOrientation =
            res.getBoolean(R.bool.hotseat_transpose_layout_with_orientation)

        val orientedContext = getContext(
            context, if (isVerticalBarLayout)
                Configuration.ORIENTATION_LANDSCAPE
            else
                Configuration.ORIENTATION_PORTRAIT
        )
        res = orientedContext.resources

        edgeMarginPx = res.getDimensionPixelSize(R.dimen.dynamic_grid_edge_margin)
        desiredWorkspaceLeftRightMarginPx = if (isVerticalBarLayout) 0 else edgeMarginPx

        val cellLayoutPaddingLeftRightMultiplier = if (!isVerticalBarLayout && isTablet)
            PORTRAIT_TABLET_LEFT_RIGHT_PADDING_MULTIPLIER else 1
        val cellLayoutPadding = res.getDimensionPixelSize(R.dimen.dynamic_grid_cell_layout_padding)
        if (isLandscape) {
            cellLayoutPaddingLeftRightPx = 0
            cellLayoutBottomPaddingPx = cellLayoutPadding
        } else {
            cellLayoutPaddingLeftRightPx = cellLayoutPaddingLeftRightMultiplier * cellLayoutPadding
            cellLayoutBottomPaddingPx = 0
        }

        verticalDragHandleSizePx = res.getDimensionPixelSize(R.dimen.vertical_drag_handle_size)
        verticalDragHandleOverlapWorkspace =
            res.getDimensionPixelSize(R.dimen.vertical_drag_handle_overlap_workspace)

        iconDrawablePaddingOriginalPx =
            res.getDimensionPixelSize(R.dimen.dynamic_grid_icon_drawable_padding)
        dropTargetBarSizePx = res.getDimensionPixelSize(R.dimen.dynamic_grid_drop_target_size)
        workspaceSpringLoadedBottomSpace =
            res.getDimensionPixelSize(R.dimen.dynamic_grid_min_spring_loaded_space)

        workspaceCellPaddingXPx = res.getDimensionPixelSize(R.dimen.dynamic_grid_cell_padding_x)

        hotseatBarTopPaddingPx =
            res.getDimensionPixelSize(R.dimen.dynamic_grid_hotseat_top_padding)
        hotseatBarBottomPaddingPx = ((if (isTallDevice) 0
        else res.getDimensionPixelSize(
            if (FeatureFlags.HOTSEAT_WIDGET)
                R.dimen.dynamic_grid_hotseat_bottom_non_tall_padding_widget
            else
                R.dimen.dynamic_grid_hotseat_bottom_non_tall_padding
        ))
                + res.getDimensionPixelSize(
            if (FeatureFlags.HOTSEAT_WIDGET)
                R.dimen.dynamic_grid_hotseat_bottom_padding_widget
            else
                R.dimen.dynamic_grid_hotseat_bottom_padding
        ))
        hotseatBarSidePaddingEndPx =
            res.getDimensionPixelSize(R.dimen.dynamic_grid_hotseat_side_padding)
        // Add a bit of space between nav bar and hotseat in vertical bar layout.
        hotseatBarSidePaddingStartPx = if (isVerticalBarLayout) verticalDragHandleSizePx else 0
        hotseatBarSizePx = ResourceUtils.pxFromDp(inv.iconSize, dm) + if (isVerticalBarLayout)
            hotseatBarSidePaddingStartPx + hotseatBarSidePaddingEndPx
        else
            (res.getDimensionPixelSize(
                if (FeatureFlags.HOTSEAT_WIDGET)
                    R.dimen.dynamic_grid_hotseat_extra_vertical_size_widget
                else
                    R.dimen.dynamic_grid_hotseat_extra_vertical_size
            )
                    + hotseatBarTopPaddingPx + hotseatBarBottomPaddingPx)

        // Calculate all of the remaining variables.
        updateAvailableDimensions(dm, res)

        // Now that we have all of the variables calculated, we can tune certain sizes.
        if (!isVerticalBarLayout && isPhone && isTallDevice) {
            // We increase the hotseat size when there is extra space.
            // ie. For a display with a large aspect ratio, we can keep the icons on the workspace
            // in portrait mode closer together by adding more height to the hotseat.
            // Note: This calculation was created after noticing a pattern in the design spec.
            var extraSpace = (cellSize.y - iconSizePx - iconDrawablePaddingPx * 2
                    - verticalDragHandleSizePx)
            hotseatBarSizePx += extraSpace
            if (!FeatureFlags.HOTSEAT_WIDGET) {
                // Set an upper bound on bottom padding for very tall devices.
                val maxExtraSpace = Math.round((hotseatBarSizePx - extraSpace) * 0.67f)
                if (extraSpace > maxExtraSpace) {
                    hotseatBarTopPaddingPx += extraSpace - maxExtraSpace
                    extraSpace = maxExtraSpace
                }
            }
            hotseatBarBottomPaddingPx += extraSpace

            // Recalculate the available dimensions using the new hotseat size.
            updateAvailableDimensions(dm, res)
        }

        if (originalIDP != null && FeatureFlags.MAINTAIN_DRAWER_GRID) {
            // Grid size change should not affect All Apps UI, so we use the original profile
            // measurements here.
            val originalProfile = (if (isLandscape)
                originalIDP.landscapeProfile
            else
                originalIDP.portraitProfile)!!
            allAppsIconSizePx = originalProfile.iconSizePx
            allAppsIconTextSizePx = originalProfile.iconTextSizePx.toFloat()
            allAppsCellHeightPx = originalProfile.allAppsCellHeightPx
            allAppsIconDrawablePaddingPx = originalProfile.iconDrawablePaddingOriginalPx
            allAppsCellWidthPx = allAppsIconSizePx + allAppsIconDrawablePaddingPx
        }
        updateWorkspacePadding()

        // This is done last, after iconSizePx is calculated above.
        mDotRendererWorkSpace = DotRenderer(
            iconSizePx, IconShape.getShapePath(),
            IconShape.DEFAULT_PATH_SIZE
        )
        mDotRendererAllApps = if (iconSizePx == allAppsIconSizePx) mDotRendererWorkSpace
        else DotRenderer(
            allAppsIconSizePx, IconShape.getShapePath(),
            IconShape.DEFAULT_PATH_SIZE
        )
    }

    fun copy(context: Context): DeviceProfile {
        val size = Point(availableWidthPx, availableHeightPx)
        return DeviceProfile(
            context, inv, originalIdp, size, size, widthPx, heightPx,
            isLandscape, isMultiWindowMode
        )
    }

    fun getMultiWindowProfile(context: Context, mwSize: Point): DeviceProfile {
        // We take the minimum sizes of this profile and it's multi-window variant to ensure that
        // the system decor is always excluded.
        mwSize.set(Math.min(availableWidthPx, mwSize.x), Math.min(availableHeightPx, mwSize.y))

        // In multi-window mode, we can have widthPx = availableWidthPx
        // and heightPx = availableHeightPx because Launcher uses the InvariantDeviceProfiles'
        // widthPx and heightPx values where it's needed.
        val profile = DeviceProfile(
            context, inv, originalIdp, mwSize, mwSize,
            mwSize.x, mwSize.y, isLandscape, true
        )

        // If there isn't enough vertical cell padding with the labels displayed, hide the labels.
        val workspaceCellPaddingY = (profile.cellSize.y - profile.iconSizePx
                - iconDrawablePaddingPx - profile.iconTextSizePx).toFloat()
        if (workspaceCellPaddingY < profile.iconDrawablePaddingPx * 2) {
            profile.adjustToHideWorkspaceLabels()
        }

        // We use these scales to measure and layout the widgets using their full invariant profile
        // sizes and then draw them scaled and centered to fit in their multi-window mode cellspans.
        val appWidgetScaleX = profile.cellSize.x.toFloat() / cellSize.x
        val appWidgetScaleY = profile.cellSize.y.toFloat() / cellSize.y
        profile.appWidgetScale.set(appWidgetScaleX, appWidgetScaleY)
        profile.updateWorkspacePadding()

        return profile
    }

    /**
     * Inverse of [getMultiWindowProfile]
     * @return device profile corresponding to the current orientation in non multi-window mode.
     */
    val fullScreenProfile: DeviceProfile
        get() = (if (isLandscape) inv.landscapeProfile else inv.portraitProfile)!!

    /**
     * Adjusts the profile so that the labels on the Workspace are hidden.
     * It is important to call this method after the All Apps variables have been set.
     */
    private fun adjustToHideWorkspaceLabels() {
        iconTextSizePx = 0
        iconDrawablePaddingPx = 0
        cellHeightPx = iconSizePx

        // In normal cases, All Apps cell height should equal the Workspace cell height.
        // Since we are removing labels from the Workspace, we need to manually compute the
        // All Apps cell height.
        val topBottomPadding = allAppsIconDrawablePaddingPx * if (isVerticalBarLayout) 2 else 1
        allAppsCellHeightPx = (allAppsIconSizePx + allAppsIconDrawablePaddingPx
                + Utilities.calculateTextHeight(allAppsIconTextSizePx)
                + topBottomPadding * 2)
    }

    private fun updateAvailableDimensions(dm: DisplayMetrics, res: Resources) {
        updateIconSize(1f, res, dm)

        // Check to see if the icons fit within the available height.  If not, then scale down.
        val usedHeight = (cellHeightPx * inv.numRows).toFloat()
        val maxHeight = availableHeightPx - totalWorkspacePadding.y
        if (usedHeight > maxHeight) {
            val scale = maxHeight / usedHeight
            updateIconSize(scale, res, dm)
        }
        updateAvailableFolderCellDimensions(dm, res)
    }

    /**
     * Updating the iconSize affects many aspects of the launcher layout, such as: iconSizePx,
     * iconTextSizePx, iconDrawablePaddingPx, cellWidth/Height, allApps* variants,
     * hotseat sizes, workspaceSpringLoadedShrinkFactor, folderIconSizePx, and folderIconOffsetYPx.
     */
    private fun updateIconSize(scale: Float, res: Resources, dm: DisplayMetrics) {
        // Workspace
        val isVerticalLayout = isVerticalBarLayout
        val invIconSizeDp = if (isVerticalLayout) inv.landscapeIconSize else inv.iconSize
        iconSizePx = Math.max(1, (ResourceUtils.pxFromDp(invIconSizeDp, dm) * scale).toInt())
        iconTextSizePx = (Utilities.pxFromSp(inv.iconTextSize, dm) * scale).toInt()
        iconDrawablePaddingPx = (iconDrawablePaddingOriginalPx * scale).toInt()

        cellHeightPx = (iconSizePx + iconDrawablePaddingPx
                + Utilities.calculateTextHeight(iconTextSizePx.toFloat()))
        val cellYPadding = (cellSize.y - cellHeightPx) / 2
        if (iconDrawablePaddingPx > cellYPadding && !isVerticalLayout && !isMultiWindowMode) {
            // Ensures that the label is closer to its corresponding icon. This is not an issue
            // with vertical bar layout or multi-window mode since the issue is handled separately
            // with their calls to {@link #adjustToHideWorkspaceLabels}.
            cellHeightPx -= iconDrawablePaddingPx - cellYPadding
            iconDrawablePaddingPx = cellYPadding
        }
        cellWidthPx = iconSizePx + iconDrawablePaddingPx

        allAppsIconSizePx = iconSizePx
        allAppsIconTextSizePx = iconTextSizePx.toFloat()
        allAppsIconDrawablePaddingPx = iconDrawablePaddingPx
        allAppsCellHeightPx = cellSize.y
        allAppsCellWidthPx = allAppsIconSizePx + allAppsIconDrawablePaddingPx

        if (isVerticalBarLayout || !showHomeLabels) {
            // Always hide the Workspace text with vertical bar layout (or when switched off).
            adjustToHideWorkspaceLabels()
        }
        if (drawerTwoLines) {
            // Eine zusätzliche Textzeile in der App-Schublade.
            allAppsCellHeightPx += Utilities.calculateTextHeight(allAppsIconTextSizePx)
        }

        // Hotseat
        if (isVerticalLayout) {
            hotseatBarSizePx = (iconSizePx + hotseatBarSidePaddingStartPx
                    + hotseatBarSidePaddingEndPx)
        }
        hotseatCellHeightPx = iconSizePx

        workspaceSpringLoadShrinkFactor = if (!isVerticalLayout) {
            val expectedWorkspaceHeight = (availableHeightPx - hotseatBarSizePx
                    - verticalDragHandleSizePx - edgeMarginPx)
            val minRequiredHeight = (dropTargetBarSizePx + workspaceSpringLoadedBottomSpace).toFloat()
            Math.min(
                res.getInteger(R.integer.config_workspaceSpringLoadShrinkPercentage) / 100.0f,
                1 - minRequiredHeight / expectedWorkspaceHeight
            )
        } else {
            res.getInteger(R.integer.config_workspaceSpringLoadShrinkPercentage) / 100.0f
        }

        // Folder icon
        folderIconSizePx = IconNormalizer.getNormalizedCircleSize(iconSizePx)
        folderIconOffsetYPx = (iconSizePx - folderIconSizePx) / 2
    }

    private fun updateAvailableFolderCellDimensions(dm: DisplayMetrics, res: Resources) {
        val folderBottomPanelSize = (res.getDimensionPixelSize(R.dimen.folder_label_padding_top)
                + res.getDimensionPixelSize(R.dimen.folder_label_padding_bottom)
                + Utilities.calculateTextHeight(res.getDimension(R.dimen.folder_label_text_size)))

        updateFolderCellSize(1f, dm, res)

        // Don't let the folder get too close to the edges of the screen.
        val folderMargin = edgeMarginPx * 2
        val totalWorkspacePadding = totalWorkspacePadding

        // Check if the icons fit within the available height.
        val contentUsedHeight = (folderCellHeightPx * inv.numFolderRows).toFloat()
        val contentMaxHeight = (availableHeightPx - totalWorkspacePadding.y - folderBottomPanelSize
                - folderMargin)
        val scaleY = contentMaxHeight / contentUsedHeight

        // Check if the icons fit within the available width.
        val contentUsedWidth = (folderCellWidthPx * inv.numFolderColumns).toFloat()
        val contentMaxWidth = availableWidthPx - totalWorkspacePadding.x - folderMargin
        val scaleX = contentMaxWidth / contentUsedWidth

        val scale = Math.min(scaleX, scaleY)
        if (scale < 1f) {
            updateFolderCellSize(scale, dm, res)
        }
    }

    private fun updateFolderCellSize(scale: Float, dm: DisplayMetrics, res: Resources) {
        folderChildIconSizePx = (ResourceUtils.pxFromDp(inv.iconSize, dm) * scale).toInt()
        folderChildTextSizePx =
            (res.getDimensionPixelSize(R.dimen.folder_child_text_size) * scale).toInt()

        val textHeight = Utilities.calculateTextHeight(folderChildTextSizePx.toFloat())
        val cellPaddingX = (res.getDimensionPixelSize(R.dimen.folder_cell_x_padding) * scale).toInt()
        val cellPaddingY = (res.getDimensionPixelSize(R.dimen.folder_cell_y_padding) * scale).toInt()

        folderCellWidthPx = folderChildIconSizePx + 2 * cellPaddingX
        folderCellHeightPx = folderChildIconSizePx + 2 * cellPaddingY + textHeight
        folderChildDrawablePaddingPx = Math.max(
            0,
            (folderCellHeightPx - folderChildIconSizePx - textHeight) / 3
        )
    }

    fun updateInsets(insets: Rect) {
        mInsets.set(insets)
        updateWorkspacePadding()
    }

    /**
     * The current device insets. This is generally same as the insets being dispatched to
     * [Insettable] elements, but can differ if the element is using a different profile.
     */
    val insets: Rect
        get() = mInsets

    val cellSize: Point
        get() = getCellSize(inv.numColumns, inv.numRows)

    private fun getCellSize(numColumns: Int, numRows: Int): Point {
        val result = Point()
        // Since we are only concerned with the overall padding, layout direction does
        // not matter.
        val padding = totalWorkspacePadding
        result.x = calculateCellWidth(
            availableWidthPx - padding.x - cellLayoutPaddingLeftRightPx * 2, numColumns
        )
        result.y = calculateCellHeight(
            availableHeightPx - padding.y - cellLayoutBottomPaddingPx, numRows
        )
        return result
    }

    val totalWorkspacePadding: Point
        get() {
            updateWorkspacePadding()
            return Point(
                workspacePadding.left + workspacePadding.right,
                workspacePadding.top + workspacePadding.bottom
            )
        }

    /**
     * Updates [workspacePadding] as a result of any internal value change to reflect the
     * new workspace padding
     */
    private fun updateWorkspacePadding() {
        val padding = workspacePadding
        if (isVerticalBarLayout) {
            padding.top = 0
            padding.bottom = edgeMarginPx
            if (isSeascape) {
                padding.left = hotseatBarSizePx
                padding.right = verticalDragHandleSizePx
            } else {
                padding.left = verticalDragHandleSizePx
                padding.right = hotseatBarSizePx
            }
        } else {
            val paddingBottom = (hotseatBarSizePx + verticalDragHandleSizePx
                    - verticalDragHandleOverlapWorkspace)
            if (isTablet) {
                // Pad the left and right of the workspace to ensure consistent spacing
                // between all icons
                // The amount of screen space available for left/right padding.
                var availablePaddingX = Math.max(
                    0, widthPx - (inv.numColumns * cellWidthPx +
                            (inv.numColumns - 1) * cellWidthPx)
                )
                availablePaddingX = Math.min(
                    availablePaddingX.toFloat(),
                    widthPx * MAX_HORIZONTAL_PADDING_PERCENT
                ).toInt()
                val availablePaddingY = Math.max(
                    0, (heightPx - edgeMarginPx - paddingBottom
                            - 2 * inv.numRows * cellHeightPx - hotseatBarTopPaddingPx
                            - hotseatBarBottomPaddingPx)
                )
                padding.set(
                    availablePaddingX / 2, edgeMarginPx + availablePaddingY / 2,
                    availablePaddingX / 2, paddingBottom + availablePaddingY / 2
                )
            } else {
                // Pad the top and bottom of the workspace with search/hotseat bar sizes
                padding.set(
                    desiredWorkspaceLeftRightMarginPx,
                    edgeMarginPx,
                    desiredWorkspaceLeftRightMarginPx,
                    paddingBottom
                )
            }
        }
    }

    val hotseatLayoutPadding: Rect
        get() {
            if (isVerticalBarLayout) {
                if (isSeascape) {
                    mHotseatPadding.set(
                        mInsets.left + hotseatBarSidePaddingStartPx,
                        mInsets.top, hotseatBarSidePaddingEndPx, mInsets.bottom
                    )
                } else {
                    mHotseatPadding.set(
                        hotseatBarSidePaddingEndPx, mInsets.top,
                        mInsets.right + hotseatBarSidePaddingStartPx, mInsets.bottom
                    )
                }
            } else {

                // We want the edges of the hotseat to line up with the edges of the workspace, but the
                // icons in the hotseat are a different size, and so don't line up perfectly. To account
                // for this, we pad the left and right of the hotseat with half of the difference of a
                // workspace cell vs a hotseat cell.
                val workspaceCellWidth = widthPx.toFloat() / inv.numColumns
                val hotseatCellWidth = widthPx.toFloat() / inv.numHotseatIcons
                val hotseatAdjustment = Math.round((workspaceCellWidth - hotseatCellWidth) / 2)
                mHotseatPadding.set(
                    hotseatAdjustment + workspacePadding.left + cellLayoutPaddingLeftRightPx,
                    hotseatBarTopPaddingPx,
                    hotseatAdjustment + workspacePadding.right + cellLayoutPaddingLeftRightPx,
                    hotseatBarBottomPaddingPx + mInsets.bottom + cellLayoutBottomPaddingPx
                )
            }
            return mHotseatPadding
        }

    /**
     * @return the bounds for which the open folders should be contained within
     */
    val absoluteOpenFolderBounds: Rect
        get() = if (isVerticalBarLayout) {
            // Folders should only appear right of the drop target bar and left of the hotseat
            Rect(
                mInsets.left + dropTargetBarSizePx + edgeMarginPx,
                mInsets.top,
                mInsets.left + availableWidthPx - hotseatBarSizePx - edgeMarginPx,
                mInsets.top + availableHeightPx
            )
        } else {
            // Folders should only appear below the drop target bar and above the hotseat
            Rect(
                mInsets.left + edgeMarginPx,
                mInsets.top + dropTargetBarSizePx + edgeMarginPx,
                mInsets.left + availableWidthPx - edgeMarginPx,
                mInsets.top + availableHeightPx - hotseatBarSizePx
                        - verticalDragHandleSizePx - edgeMarginPx
            )
        }

    /**
     * When `true`, the device is in landscape mode and the hotseat is on the right column.
     * When `false`, either device is in portrait mode or the device is in landscape mode and
     * the hotseat is on the bottom row.
     */
    val isVerticalBarLayout: Boolean
        get() = isLandscape && transposeLayoutWithOrientation

    /**
     * Updates orientation information and returns true if it has changed from the previous value.
     */
    fun updateIsSeascape(context: Context): Boolean {
        if (isVerticalBarLayout) {
            val isSeascape = (DefaultDisplay.INSTANCE.get(context).info.rotation
                    == Surface.ROTATION_270)
            if (mIsSeascape != isSeascape) {
                mIsSeascape = isSeascape
                return true
            }
        }
        return false
    }

    val isSeascape: Boolean
        get() = isVerticalBarLayout && mIsSeascape

    fun shouldFadeAdjacentWorkspaceScreens(): Boolean {
        return isVerticalBarLayout || isLargeTablet
    }

    fun getCellHeight(@ContainerType containerType: Int): Int {
        return when (containerType) {
            CellLayout.WORKSPACE -> cellHeightPx
            CellLayout.FOLDER -> folderCellHeightPx
            CellLayout.HOTSEAT -> hotseatCellHeightPx
            else ->                 // ??
                0
        }
    }

    /**
     * Callback when a component changes the DeviceProfile associated with it, as a result of
     * configuration change
     */
    fun interface OnDeviceProfileChangeListener {

        /**
         * Called when the device profile is reassigned. Note that for layout and measurements, it
         * is sufficient to listen for inset changes. Use this callback when you need to perform
         * a one time operation.
         */
        fun onDeviceProfileChanged(dp: DeviceProfile)
    }

    companion object {
        /**
         * The maximum amount of left/right workspace padding as a percentage of the screen width.
         * To be clear, this means that up to 7% of the screen width can be used as left padding, and
         * 7% of the screen width can be used as right padding.
         */
        private const val MAX_HORIZONTAL_PADDING_PERCENT = 0.14f

        private const val TALL_DEVICE_ASPECT_RATIO_THRESHOLD = 2.0f

        // To evenly space the icons, increase the left/right margins for tablets in portrait mode.
        private const val PORTRAIT_TABLET_LEFT_RIGHT_PADDING_MULTIPLIER = 4

        @JvmStatic
        fun calculateCellWidth(width: Int, countX: Int): Int {
            return width / countX
        }

        @JvmStatic
        fun calculateCellHeight(height: Int, countY: Int): Int {
            return height / countY
        }

        private fun getContext(c: Context, orientation: Int): Context {
            val context = Configuration(c.resources.configuration)
            context.orientation = orientation
            return c.createConfigurationContext(context)
        }
    }
}
