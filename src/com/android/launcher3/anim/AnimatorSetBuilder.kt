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
package com.android.launcher3.anim

import android.animation.Animator
import android.animation.AnimatorSet
import android.util.SparseArray
import android.view.animation.Interpolator

/**
 * Utility class for building animator set
 */
open class AnimatorSetBuilder {

    @JvmField
    protected val mAnims = ArrayList<Animator>()

    private val mInterpolators = SparseArray<Interpolator>()
    private val mOnFinishRunnables: MutableList<Runnable> = ArrayList()

    private var mFlags = 0

    open fun play(anim: Animator) {
        mAnims.add(anim)
    }

    open fun addOnFinishRunnable(onFinishRunnable: Runnable) {
        mOnFinishRunnables.add(onFinishRunnable)
    }

    open fun build(): AnimatorSet {
        val anim = AnimatorSet()
        anim.playTogether(mAnims)
        if (mOnFinishRunnables.isNotEmpty()) {
            anim.addListener(object : AnimationSuccessListener() {
                override fun onAnimationSuccess(animator: Animator) {
                    for (onFinishRunnable in mOnFinishRunnables) {
                        onFinishRunnable.run()
                    }
                    mOnFinishRunnables.clear()
                }
            })
        }
        return anim
    }

    fun getInterpolator(animId: Int, fallback: Interpolator?): Interpolator? =
        mInterpolators.get(animId, fallback)

    fun setInterpolator(animId: Int, interpolator: Interpolator?) {
        mInterpolators.put(animId, interpolator)
    }

    fun addFlag(flag: Int) {
        mFlags = mFlags or flag
    }

    fun hasFlag(flag: Int): Boolean = (mFlags and flag) != 0

    companion object {
        const val ANIM_VERTICAL_PROGRESS = 0
        const val ANIM_WORKSPACE_SCALE = 1
        const val ANIM_WORKSPACE_TRANSLATE = 2
        const val ANIM_WORKSPACE_FADE = 3
        const val ANIM_HOTSEAT_SCALE = 4
        const val ANIM_HOTSEAT_TRANSLATE = 5
        const val ANIM_OVERVIEW_SCALE = 6
        const val ANIM_OVERVIEW_TRANSLATE_X = 7
        const val ANIM_OVERVIEW_TRANSLATE_Y = 8
        const val ANIM_OVERVIEW_FADE = 9
        const val ANIM_ALL_APPS_FADE = 10
        const val ANIM_OVERVIEW_SCRIM_FADE = 11
        const val ANIM_ALL_APPS_HEADER_FADE = 12 // e.g. predictions

        const val FLAG_DONT_ANIMATE_OVERVIEW = 1 shl 0
    }
}
