package com.android.launcher3.allapps

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.util.FloatProperty
import com.android.launcher3.DeviceProfile
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS_CONTENT
import com.android.launcher3.LauncherState.Companion.ALL_APPS_HEADER_EXTRA
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherState.Companion.VERTICAL_SWIPE_INDICATOR
import com.android.launcher3.LauncherStateManager.AnimationConfig
import com.android.launcher3.LauncherStateManager.StateHandler
import com.android.launcher3.R
import com.android.launcher3.anim.AnimationSuccessListener
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_ALL_APPS_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_ALL_APPS_HEADER_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_VERTICAL_PROGRESS
import com.android.launcher3.anim.Interpolators.FAST_OUT_SLOW_IN
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.anim.PropertySetter.Companion.NO_ANIM_PROPERTY_SETTER
import com.android.launcher3.anim.SpringObjectAnimator
import com.android.launcher3.util.SystemUiController.Companion.UI_STATE_ALL_APPS
import com.android.launcher3.util.Themes
import com.android.launcher3.views.ScrimView

/**
 * Handles AllApps view transition.
 * 1) Slides all apps view using direct manipulation
 * 2) When finger is released, animate to either top or bottom accordingly.
 *
 * Algorithm:
 * If release velocity > THRES1, snap according to the direction of movement.
 * If release velocity < THRES1, snap according to either top or bottom depending on whether it's
 * closer to top or closer to the page indicator.
 */
class AllAppsTransitionController(private val mLauncher: Launcher) :
    StateHandler, OnDeviceProfileChangeListener {

    private lateinit var mAppsView: AllAppsContainerView
    private var mScrimView: ScrimView? = null

    private val mIsDarkTheme: Boolean
    private var mIsVerticalLayout: Boolean

    // Animation in this class is controlled by a single variable {@link mProgress}.
    // Visually, it represents top y coordinate of the all apps container if multiplied with
    // {@link mShiftRange}.

    // When {@link mProgress} is 0, all apps container is pulled up.
    // When {@link mProgress} is 1, all apps container is pulled down.
    var shiftRange: Float      // changes depending on the orientation
        private set
    private var mProgress: Float        // [0, 1], mShiftRange * mProgress = shiftCurrent

    private var mScrollRangeDelta = 0f

    init {
        shiftRange = mLauncher.deviceProfile.heightPx.toFloat()
        mProgress = 1f

        mIsDarkTheme = Themes.getAttrBoolean(mLauncher, R.attr.isMainColorDark)
        mIsVerticalLayout = mLauncher.deviceProfile.isVerticalBarLayout
        mLauncher.addOnDeviceProfileChangeListener(this)
    }

    override fun onDeviceProfileChanged(dp: DeviceProfile) {
        mIsVerticalLayout = dp.isVerticalBarLayout
        setScrollRangeDelta(mScrollRangeDelta)

        if (mIsVerticalLayout) {
            mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = 1f
            mLauncher.hotseat.translationY = 0f
            mLauncher.workspace.pageIndicator?.translationY = 0f
        }
    }

    /**
     * Note: the setter should not be called outside this class. It is public because it is used
     * in xml-based animations which also handle updating the appropriate UI.
     *
     * value between 0 and 1, 0 shows all apps and 1 shows workspace
     *
     * @see setState
     * @see setStateWithAnimation
     */
    var progress: Float
        get() = mProgress
        set(progress) {
            mProgress = progress
            val scrimView = mScrimView!!
            scrimView.setProgress(progress)
            val shiftCurrent = progress * shiftRange

            mAppsView.translationY = shiftCurrent

            // Use a light system UI (dark icons) if all apps is behind at least half of the
            // status bar.
            val forceChange = shiftCurrent - scrimView.dragHandleSize <=
                    mLauncher.deviceProfile.insets.top / 2
            if (forceChange) {
                mLauncher.systemUiController.updateUiState(UI_STATE_ALL_APPS, !mIsDarkTheme)
            } else {
                mLauncher.systemUiController.updateUiState(UI_STATE_ALL_APPS, 0)
            }
        }

    /**
     * Sets the vertical transition progress to {@param state} and updates all the dependent UI
     * accordingly.
     */
    override fun setState(state: LauncherState) {
        progress = state.getVerticalProgress(mLauncher)
        setAlphas(state, null, AnimatorSetBuilder())
        onProgressAnimationEnd()
    }

    /**
     * Creates an animation which updates the vertical transition progress and updates all the
     * dependent UI using various animation events
     */
    override fun setStateWithAnimation(toState: LauncherState,
            builder: AnimatorSetBuilder, config: AnimationConfig) {
        val targetProgress = toState.getVerticalProgress(mLauncher)
        if (mProgress.compareTo(targetProgress) == 0) {
            setAlphas(toState, config, builder)
            // Fail fast
            onProgressAnimationEnd()
            return
        }

        if (!config.playNonAtomicComponent()) {
            // There is no atomic component for the all apps transition, so just return early.
            return
        }

        val interpolator = if (config.userControlled) LINEAR else if (toState === OVERVIEW)
            builder.getInterpolator(ANIM_OVERVIEW_SCALE, FAST_OUT_SLOW_IN)
        else FAST_OUT_SLOW_IN
        val anim = createSpringAnimation(mProgress, targetProgress)
        anim.duration = config.duration
        anim.interpolator = builder.getInterpolator(ANIM_VERTICAL_PROGRESS, interpolator)
        anim.addListener(progressAnimatorListener)

        builder.play(anim)

        setAlphas(toState, config, builder)
    }

    fun createSpringAnimation(vararg progressValues: Float): Animator {
        return SpringObjectAnimator(this, ALL_APPS_PROGRESS, 1f / shiftRange,
            SPRING_DAMPING_RATIO, SPRING_STIFFNESS, *progressValues)
    }

    private fun setAlphas(toState: LauncherState, config: AnimationConfig?,
            builder: AnimatorSetBuilder) {
        setAlphas(toState.getVisibleElements(mLauncher), config, builder)
    }

    fun setAlphas(visibleElements: Int, config: AnimationConfig?, builder: AnimatorSetBuilder) {
        val setter: PropertySetter = config?.getPropertySetter(builder) ?: NO_ANIM_PROPERTY_SETTER
        val hasHeaderExtra = (visibleElements and ALL_APPS_HEADER_EXTRA) != 0
        val hasAllAppsContent = (visibleElements and ALL_APPS_CONTENT) != 0

        val allAppsFade = builder.getInterpolator(ANIM_ALL_APPS_FADE, LINEAR)
        val headerFade = builder.getInterpolator(ANIM_ALL_APPS_HEADER_FADE, allAppsFade)
        setter.setViewAlpha(mAppsView.contentView, if (hasAllAppsContent) 1f else 0f, allAppsFade)
        setter.setViewAlpha(mAppsView.scrollBar, if (hasAllAppsContent) 1f else 0f, allAppsFade)
        mAppsView.floatingHeaderView.setContentVisibility(hasHeaderExtra, hasAllAppsContent,
            setter, headerFade, allAppsFade)
        mAppsView.searchUiManager.setContentVisibility(visibleElements, setter, allAppsFade)

        setter.setInt(mScrimView!!, ScrimView.DRAG_HANDLE_ALPHA,
            if ((visibleElements and VERTICAL_SWIPE_INDICATOR) != 0) 255 else 0, allAppsFade)
    }

    val progressAnimatorListener: AnimatorListenerAdapter
        get() = object : AnimationSuccessListener() {
            override fun onAnimationSuccess(animator: Animator) {
                onProgressAnimationEnd()
            }
        }

    fun setupViews(appsView: AllAppsContainerView) {
        mAppsView = appsView
        mScrimView = mLauncher.findViewById(R.id.scrim_view)
    }

    /**
     * Updates the total scroll range but does not update the UI.
     */
    fun setScrollRangeDelta(delta: Float) {
        mScrollRangeDelta = delta
        shiftRange = mLauncher.deviceProfile.heightPx - mScrollRangeDelta

        mScrimView?.reInitUi()
    }

    /**
     * Set the final view states based on the progress.
     * TODO: This logic should go in {@link LauncherState}
     */
    private fun onProgressAnimationEnd() {
        if (mProgress.compareTo(1f) == 0) {
            mAppsView.reset(false /* animate */)
        } else if (isAllAppsExpanded) {
            mAppsView.onScrollUpEnd()
        }
    }

    private val isAllAppsExpanded: Boolean
        get() = mProgress.compareTo(0f) == 0

    fun highlightWorkTabIfNecessary() {
        if (isAllAppsExpanded) {
            mAppsView.highlightWorkTabIfNecessary()
        }
    }

    companion object {
        private const val SPRING_DAMPING_RATIO = 0.9f
        private const val SPRING_STIFFNESS = 600f

        @JvmField
        val ALL_APPS_PROGRESS: FloatProperty<AllAppsTransitionController> =
            object : FloatProperty<AllAppsTransitionController>("allAppsProgress") {

                override fun get(controller: AllAppsTransitionController): Float {
                    return controller.mProgress
                }

                override fun setValue(controller: AllAppsTransitionController, progress: Float) {
                    controller.progress = progress
                }
            }

        private const val APPS_VIEW_ALPHA_CHANNEL_INDEX = 0
    }
}
