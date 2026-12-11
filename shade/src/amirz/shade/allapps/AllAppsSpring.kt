package amirz.shade.allapps

import android.graphics.Canvas
import android.widget.EdgeEffect
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.dynamicanimation.animation.SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
import androidx.dynamicanimation.animation.SpringForce.STIFFNESS_LOW
import androidx.dynamicanimation.animation.SpringForce.STIFFNESS_MEDIUM

internal class AllAppsSpring(private val mView: AllAppsView) {
    private val mSpring: SpringAnimation = SpringAnimation(this, DAMPED_SCROLL, 0f)
    private var mDisplacement = 0f

    init {
        mSpring.spring = SpringForce(0f)
            .setStiffness(STIFFNESS)
            .setDampingRatio(DAMPING_RATIO)
    }

    private fun updateView() {
        mView.setDampedScrollShift(mDisplacement)
    }

    fun createSide(multiplier: Float): EdgeEffect = object : EdgeEffect(mView.context) {
        private var mFinished = false

        override fun isFinished(): Boolean = mFinished

        override fun draw(canvas: Canvas): Boolean = false

        @Deprecated("Deprecated in Java")
        override fun onPull(deltaDistance: Float) {
            onPull(deltaDistance, 0.5f)
        }

        override fun onPull(deltaDistance: Float, displacement: Float) {
            mDisplacement += multiplier * deltaDistance * mView.height * DRAG_SCALE
            updateView()
            mFinished = false
        }

        override fun onAbsorb(velocity: Int) {
            mSpring.setStartVelocity(multiplier * velocity * ABSORB_SCALE)
            mSpring.start()
            mFinished = false
        }

        override fun onRelease() {
            mSpring.start()
            mFinished = true
        }
    }

    companion object {
        private const val STIFFNESS = (STIFFNESS_MEDIUM + STIFFNESS_LOW) / 2
        private const val DAMPING_RATIO = DAMPING_RATIO_MEDIUM_BOUNCY
        private const val ABSORB_SCALE = 0.33f
        private const val DRAG_SCALE = 0.11f

        private val DAMPED_SCROLL = object : FloatPropertyCompat<AllAppsSpring>("value") {
            override fun getValue(obj: AllAppsSpring): Float = obj.mDisplacement

            override fun setValue(obj: AllAppsSpring, value: Float) {
                obj.mDisplacement = value
                obj.updateView()
            }
        }
    }
}
