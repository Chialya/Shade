package com.android.launcher3.anim

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.view.View

/**
 * Helper class to build a list of [PropertyValuesHolder] for view properties
 */
open class PropertyListBuilder {

    private val mProperties = ArrayList<PropertyValuesHolder>()

    fun translationX(value: Float): PropertyListBuilder {
        mProperties.add(PropertyValuesHolder.ofFloat(View.TRANSLATION_X, value))
        return this
    }

    fun translationY(value: Float): PropertyListBuilder {
        mProperties.add(PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, value))
        return this
    }

    fun scaleX(value: Float): PropertyListBuilder {
        mProperties.add(PropertyValuesHolder.ofFloat(View.SCALE_X, value))
        return this
    }

    fun scaleY(value: Float): PropertyListBuilder {
        mProperties.add(PropertyValuesHolder.ofFloat(View.SCALE_Y, value))
        return this
    }

    /**
     * Helper method to set both scaleX and scaleY
     */
    fun scale(value: Float): PropertyListBuilder = scaleX(value).scaleY(value)

    fun alpha(value: Float): PropertyListBuilder {
        mProperties.add(PropertyValuesHolder.ofFloat(View.ALPHA, value))
        return this
    }

    fun build(view: View): ObjectAnimator =
        ObjectAnimator.ofPropertyValuesHolder(view, *mProperties.toTypedArray())
}
