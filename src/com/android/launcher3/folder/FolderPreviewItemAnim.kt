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
package com.android.launcher3.folder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.FloatArrayEvaluator
import android.animation.ObjectAnimator
import android.util.Property

/**
 * Animates a Folder preview item.
 *
 * @param params layout params to animate
 * @param index0 original index of the item to be animated
 * @param items0 original number of items in the preview
 * @param index1 new index of the item to be animated
 * @param items1 new number of items in the preview
 * @param duration duration in ms of the animation
 * @param onCompleteRunnable runnable to execute upon animation completion
 */
class FolderPreviewItemAnim internal constructor(
    private val mItemManager: PreviewItemManager,
    private val mParams: PreviewItemDrawingParams,
    index0: Int, items0: Int, index1: Int, items1: Int,
    duration: Int, onCompleteRunnable: Runnable?
) {

    private val mAnimator: ObjectAnimator

    @JvmField
    val finalState: FloatArray

    init {
        mItemManager.computePreviewItemDrawingParams(index1, items1, sTmpParams)
        finalState = floatArrayOf(sTmpParams.scale, sTmpParams.transX, sTmpParams.transY)

        mItemManager.computePreviewItemDrawingParams(index0, items0, sTmpParams)
        val startState = floatArrayOf(sTmpParams.scale, sTmpParams.transX, sTmpParams.transY)

        mAnimator = ObjectAnimator.ofObject(this, PARAMS, FloatArrayEvaluator(),
            startState, finalState)
        mAnimator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                onCompleteRunnable?.run()
                mParams.anim = null
            }
        })
        mAnimator.duration = duration.toLong()
    }

    private fun setParams(values: FloatArray) {
        mParams.scale = values[0]
        mParams.transX = values[1]
        mParams.transY = values[2]
        mItemManager.onParamsChanged()
    }

    fun start() {
        mAnimator.start()
    }

    fun cancel() {
        mAnimator.cancel()
    }

    fun hasEqualFinalState(anim: FolderPreviewItemAnim): Boolean {
        return finalState.contentEquals(anim.finalState)
    }

    companion object {
        private val PARAMS: Property<FolderPreviewItemAnim, FloatArray> =
            object : Property<FolderPreviewItemAnim, FloatArray>(FloatArray::class.java,
                "params") {
                override fun get(anim: FolderPreviewItemAnim): FloatArray {
                    sTempParamsArray[0] = anim.mParams.scale
                    sTempParamsArray[1] = anim.mParams.transX
                    sTempParamsArray[2] = anim.mParams.transY
                    return sTempParamsArray
                }

                override fun set(anim: FolderPreviewItemAnim, value: FloatArray) {
                    anim.setParams(value)
                }
            }

        private val sTmpParams = PreviewItemDrawingParams(0f, 0f, 0f, 0f)
        private val sTempParamsArray = FloatArray(3)
    }
}
