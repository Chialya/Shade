/*
 * Copyright (C) 2018 The Android Open Source Project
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
package com.android.launcher3.views

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.util.SparseBooleanArray
import android.view.View
import android.widget.EdgeEffect
import android.widget.RelativeLayout
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.dynamicanimation.animation.SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
import androidx.dynamicanimation.animation.SpringForce.STIFFNESS_LOW
import androidx.dynamicanimation.animation.SpringForce.STIFFNESS_MEDIUM
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.EdgeEffectFactory

open class SpringRelativeLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : RelativeLayout(context, attrs, defStyleAttr) {

    @JvmField
    protected val mSpringViews = SparseBooleanArray()
    private val mSpring: SpringAnimation

    private var mDampedScrollShift = 0f
    private var mActiveEdge: SpringEdgeEffect? = null

    init {
        mSpring = SpringAnimation(this, DAMPED_SCROLL, 0f)
        mSpring.spring = SpringForce(0f)
            .setStiffness(STIFFNESS)
            .setDampingRatio(DAMPING_RATIO)
    }

    fun addSpringView(id: Int) {
        mSpringViews.put(id, true)
    }

    fun removeSpringView(id: Int) {
        mSpringViews.delete(id)
        invalidate()
    }

    /**
     * Used to clip the canvas when drawing child views during overscroll.
     */
    open fun getCanvasClipTopForOverscroll(): Int = 0

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (mDampedScrollShift != 0f && mSpringViews.get(child.id)) {
            val saveCount = canvas.save()

            canvas.clipRect(0, getCanvasClipTopForOverscroll(), width, height)
            canvas.translate(0f, mDampedScrollShift)
            val result = super.drawChild(canvas, child, drawingTime)

            canvas.restoreToCount(saveCount)

            return result
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    private fun setActiveEdge(edge: SpringEdgeEffect) {
        val active = mActiveEdge
        if (active !== edge && active != null) {
            active.mDistance = 0f
        }
        mActiveEdge = edge
    }

    protected open fun setDampedScrollShift(shift: Float) {
        if (shift != mDampedScrollShift) {
            mDampedScrollShift = shift
            invalidate()
        }
    }

    private fun finishScrollWithVelocity(velocity: Float) {
        mSpring.setStartVelocity(velocity)
        mSpring.setStartValue(mDampedScrollShift)
        mSpring.start()
    }

    protected fun finishWithShiftAndVelocity(
        shift: Float, velocity: Float,
        listener: DynamicAnimation.OnAnimationEndListener
    ) {
        setDampedScrollShift(shift)
        mSpring.addEndListener(listener)
        finishScrollWithVelocity(velocity)
    }

    open fun createEdgeEffectFactory(): EdgeEffectFactory = SpringEdgeEffectFactory()

    private inner class SpringEdgeEffectFactory : EdgeEffectFactory() {

        override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect {
            when (direction) {
                DIRECTION_TOP -> return SpringEdgeEffect(context, +VELOCITY_MULTIPLIER)
                DIRECTION_BOTTOM -> return SpringEdgeEffect(context, -VELOCITY_MULTIPLIER)
            }
            return super.createEdgeEffect(view, direction)
        }
    }

    private inner class SpringEdgeEffect(
        context: Context,
        private val mVelocityMultiplier: Float
    ) : EdgeEffect(context) {

        var mDistance = 0f

        override fun draw(canvas: Canvas): Boolean = false

        override fun onAbsorb(velocity: Int) {
            finishScrollWithVelocity(velocity * mVelocityMultiplier)
        }

        override fun onPull(deltaDistance: Float, displacement: Float) {
            setActiveEdge(this)
            mDistance += deltaDistance * (mVelocityMultiplier / 3f)
            setDampedScrollShift(mDistance * height)
        }

        override fun onRelease() {
            mDistance = 0f
            finishScrollWithVelocity(0f)
        }
    }

    private companion object {
        const val STIFFNESS = (STIFFNESS_MEDIUM + STIFFNESS_LOW) / 2
        const val DAMPING_RATIO = DAMPING_RATIO_MEDIUM_BOUNCY
        const val VELOCITY_MULTIPLIER = 0.3f

        val DAMPED_SCROLL = object : FloatPropertyCompat<SpringRelativeLayout>("value") {
            override fun getValue(obj: SpringRelativeLayout): Float = obj.mDampedScrollShift

            override fun setValue(obj: SpringRelativeLayout, value: Float) {
                obj.setDampedScrollShift(value)
            }
        }
    }
}
