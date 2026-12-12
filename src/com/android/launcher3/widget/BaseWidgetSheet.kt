/*
 * Copyright (C) 2017 The Android Open Source Project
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
package com.android.launcher3.widget

import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.View
import android.view.View.OnClickListener
import android.view.View.OnLongClickListener
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Toast
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.popup.PopupDataProvider
import com.android.launcher3.touch.ItemLongClickListener
import com.android.launcher3.uioverrides.WallpaperColorInfo
import com.android.launcher3.util.SystemUiController
import com.android.launcher3.util.Themes
import com.android.launcher3.views.AbstractSlideInView
import com.android.launcher3.views.BaseDragLayer

/**
 * Base class for various widgets popup
 */
abstract class BaseWidgetSheet(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
    AbstractSlideInView(context, attrs, defStyleAttr), OnClickListener, OnLongClickListener,
    DragSource, PopupDataProvider.PopupDataChangeListener {

    /* Touch handling related member variables. */
    private var mWidgetInstructionToast: Toast? = null

    @JvmField
    protected val mColorScrim: View = createColorScrim(context)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.popupDataProvider.setChangeListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.popupDataProvider.setChangeListener(null)
    }

    final override fun onClick(v: View) {
        // Let the user know that they have to long press to add a widget
        mWidgetInstructionToast?.cancel()

        val msg = Utilities.wrapForTts(
            context.getText(R.string.long_press_widget_to_add),
            context.getString(R.string.long_accessible_way_to_add))
        val toast = Toast.makeText(context, msg, Toast.LENGTH_SHORT)
        mWidgetInstructionToast = toast
        toast.show()
    }

    override fun onLongClick(v: View): Boolean {
        if (!ItemLongClickListener.canStartDrag(mLauncher)) return false

        if (v is WidgetCell) {
            return beginDraggingWidget(v)
        }
        return true
    }

    protected fun attachToContainer() {
        getPopupContainer().addView(mColorScrim)
        getPopupContainer().addView(this)
    }

    override fun setTranslationShift(translationShift: Float) {
        super.setTranslationShift(translationShift)
        mColorScrim.alpha = 1 - mTranslationShift
    }

    private fun beginDraggingWidget(v: WidgetCell): Boolean {
        // Get the widget preview as the drag representation
        val image = v.widgetView

        // If the ImageView doesn't have a drawable yet, the widget preview hasn't been loaded and
        // we abort the drag.
        val bitmap = image.bitmap ?: return false

        val loc = IntArray(2)
        getPopupContainer().getLocationInDragLayer(image, loc)

        PendingItemDragHelper(v).startDrag(
            image.bitmapBounds, bitmap.width, image.width,
            Point(loc[0], loc[1]), this, DragOptions())
        close(true)
        return true
    }

    //
    // Drag related handling methods that implement {@link DragSource} interface.
    //

    override fun onDropCompleted(target: View?, d: DragObject?, success: Boolean) {}

    override fun onCloseComplete() {
        super.onCloseComplete()
        getPopupContainer().removeView(mColorScrim)
        clearNavBarColor()
    }

    protected fun clearNavBarColor() {
        getSystemUiController().updateUiState(
            SystemUiController.UI_STATE_WIDGET_BOTTOM_SHEET, 0)
    }

    protected fun setupNavBarColor() {
        val isSheetDark = Themes.getAttrBoolean(context, R.attr.isMainColorDark)
        getSystemUiController().updateUiState(
            SystemUiController.UI_STATE_WIDGET_BOTTOM_SHEET,
            if (isSheetDark) SystemUiController.FLAG_DARK_NAV else SystemUiController.FLAG_LIGHT_NAV)
    }

    protected abstract fun getElementsRowCount(): Int

    protected open fun getSystemUiController(): SystemUiController = mLauncher.systemUiController

    private companion object {
        fun createColorScrim(context: Context): View {
            val view = View(context)
            view.forceHasOverlappingRendering(false)

            val colors = WallpaperColorInfo.getInstance(context)
            val alpha = context.resources.getInteger(R.integer.extracted_color_gradient_alpha)
            view.setBackgroundColor(setColorAlphaBound(colors.getSecondaryColor(), alpha))

            val lp = BaseDragLayer.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            lp.ignoreInsets = true
            view.layoutParams = lp

            return view
        }
    }
}
