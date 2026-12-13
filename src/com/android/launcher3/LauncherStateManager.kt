/*
 * Copyright (C) 2015 The Android Open Source Project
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
import android.animation.AnimatorSet
import android.os.Handler
import android.os.Looper
import androidx.annotation.IntDef
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.anim.AnimationSuccessListener
import com.android.launcher3.anim.AnimatorPlaybackController
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.anim.PropertySetter.AnimatedPropertySetter
import com.android.launcher3.anim.PropertySetter.Companion.NO_ANIM_PROPERTY_SETTER
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.uioverrides.UiFactory
import java.io.PrintWriter

/**
 * TODO: figure out what kind of tests we can write for this
 *
 * Things to test when changing the following class.
 *   - Home from workspace
 *          - from center screen
 *          - from other screens
 *   - Home from all apps
 *          - from center screen
 *          - from other screens
 *   - Back from all apps
 *          - from center screen
 *          - from other screens
 *   - Launch app from workspace and quit
 *          - with back
 *          - with home
 *   - Launch app from all apps and quit
 *          - with back
 *          - with home
 *   - Go to a screen that's not the default, then all
 *     apps, and launch and app, and go back
 *          - with back
 *          -with home
 *   - On workspace, long press power and go back
 *          - with back
 *          - with home
 *   - On all apps, long press power and go back
 *          - with back
 *          - with home
 *   - On workspace, power off
 *   - On all apps, power off
 *   - Launch an app and turn off the screen while in that app
 *          - Go back with home key
 *          - Go back with back key  TODO: make this not go to workspace
 *          - From all apps
 *          - From workspace
 *   - Enter and exit car mode (becase it causes an extra configuration changed)
 *          - From all apps
 *          - From the center workspace
 *          - From another workspace
 */
open class LauncherStateManager(private val mLauncher: Launcher) {

    // We separate the state animations into "atomic" and "non-atomic" components. The atomic
    // components may be run atomically - that is, all at once, instead of user-controlled. However,
    // atomic components are not restricted to this purpose; they can be user-controlled alongside
    // non atomic components as well. Note that each gesture model has exactly one atomic component,
    // ATOMIC_OVERVIEW_SCALE_COMPONENT *or* ATOMIC_OVERVIEW_PEEK_COMPONENT.
    @IntDef(
        flag = true,
        value = [NON_ATOMIC_COMPONENT, ATOMIC_OVERVIEW_SCALE_COMPONENT, ATOMIC_OVERVIEW_PEEK_COMPONENT]
    )
    @Retention(AnnotationRetention.SOURCE)
    annotation class AnimationComponents

    private val mConfig = AnimationConfig()
    private val mUiHandler: Handler = Handler(Looper.getMainLooper())
    private val mListeners = ArrayList<StateListener>()

    // Animators which are run on properties also controlled by state animations.
    private var mStateElementAnimators: Array<Animator?>? = null

    private var mStateHandlers: Array<StateHandler>? = null

    var state: LauncherState = NORMAL
        private set

    private var mLastStableState: LauncherState = NORMAL

    var currentStableState: LauncherState = NORMAL
        private set

    private var mRestState: LauncherState? = null

    fun dump(prefix: String, writer: PrintWriter) {
        writer.println(prefix + "LauncherState:")
        writer.println(prefix + "\tmLastStableState:" + mLastStableState)
        writer.println(prefix + "\tmCurrentStableState:" + currentStableState)
        writer.println(prefix + "\tmState:" + state)
        writer.println(prefix + "\tmRestState:" + mRestState)
        writer.println(prefix + "\tisInTransition:" + (mConfig.mCurrentAnimation != null))
    }

    val stateHandlers: Array<StateHandler>
        get() {
            var handlers = mStateHandlers
            if (handlers == null) {
                handlers = UiFactory.getStateHandler(mLauncher)
                mStateHandlers = handlers
            }
            return handlers
        }

    fun addStateListener(listener: StateListener) {
        mListeners.add(listener)
    }

    fun removeStateListener(listener: StateListener) {
        mListeners.remove(listener)
    }

    /**
     * Returns true if the state changes should be animated.
     */
    fun shouldAnimateStateChange(): Boolean {
        return !mLauncher.isForceInvisible && mLauncher.isStarted
    }

    /**
     * @see goToState
     */
    fun goToState(state: LauncherState) {
        goToState(state, shouldAnimateStateChange())
    }

    /**
     * @see goToState
     */
    fun goToState(state: LauncherState, animated: Boolean) {
        goToState(state, animated, 0, null)
    }

    /**
     * Changes the Launcher state to the provided state.
     *
     * @param animated false if the state should change immediately without any animation,
     * true otherwise
     * @paras onCompleteRunnable any action to perform at the end of the transition, of null.
     */
    fun goToState(state: LauncherState, animated: Boolean, onCompleteRunnable: Runnable?) {
        goToState(state, animated, 0, onCompleteRunnable)
    }

    /**
     * Changes the Launcher state to the provided state after the given delay.
     */
    fun goToState(state: LauncherState, delay: Long, onCompleteRunnable: Runnable?) {
        goToState(state, true, delay, onCompleteRunnable)
    }

    /**
     * Changes the Launcher state to the provided state after the given delay.
     */
    fun goToState(state: LauncherState, delay: Long) {
        goToState(state, true, delay, null)
    }

    /**
     * Updates the UI to [state] while keeping any running animation.
     *
     * @param cancelCurrentAnimation true if the current animation should also be cancelled
     */
    @JvmOverloads
    fun reapplyState(cancelCurrentAnimation: Boolean = false) {
        val wasInAnimation = mConfig.mCurrentAnimation != null
        if (cancelCurrentAnimation) {
            cancelAllStateElementAnimation()
            cancelAnimation()
        }
        if (mConfig.mCurrentAnimation == null) {
            for (handler in stateHandlers) {
                handler.setState(state)
            }
            if (wasInAnimation) {
                onStateTransitionEnd(state)
            }
        }
    }

    private fun goToState(
        state: LauncherState, animated: Boolean, delay: Long,
        onCompleteRunnable: Runnable?
    ) {
        val animate = animated and Utilities.areAnimationsEnabled(mLauncher)
        if (mLauncher.isInState(state)) {
            val currentAnimation = mConfig.mCurrentAnimation
            if (currentAnimation == null) {
                // Run any queued runnable
                onCompleteRunnable?.run()
                return
            } else if (!mConfig.userControlled && animate && mConfig.mTargetState === state) {
                // We are running the same animation as requested
                if (onCompleteRunnable != null) {
                    currentAnimation.addListener(object : AnimationSuccessListener() {
                        override fun onAnimationSuccess(animator: Animator) {
                            onCompleteRunnable.run()
                        }
                    })
                }
                return
            }
        }

        // Cancel the current animation. This will reset mState to mCurrentStableState, so store it.
        val fromState = this.state
        mConfig.reset()

        if (!animate) {
            cancelAllStateElementAnimation()
            onStateTransitionStart(state)
            for (handler in stateHandlers) {
                handler.setState(state)
            }

            onStateTransitionEnd(state)

            // Run any queued runnable
            onCompleteRunnable?.run()
            return
        }

        if (delay > 0) {
            // Create the animation after the delay as some properties can change between preparing
            // the animation and running the animation.
            val startChangeId = mConfig.mChangeId
            mUiHandler.postDelayed({
                if (mConfig.mChangeId == startChangeId) {
                    goToStateAnimated(state, fromState, onCompleteRunnable)
                }
            }, delay)
        } else {
            goToStateAnimated(state, fromState, onCompleteRunnable)
        }
    }

    private fun goToStateAnimated(
        state: LauncherState, fromState: LauncherState,
        onCompleteRunnable: Runnable?
    ) {
        // Since state NORMAL can be reached from multiple states, just assume that the
        // transition plays in reverse and use the same duration as previous state.
        mConfig.duration = (if (state === NORMAL) fromState.transitionDuration
        else state.transitionDuration).toLong()

        val builder = AnimatorSetBuilder()
        prepareForAtomicAnimation(fromState, state, builder)
        val animation = createAnimationToNewWorkspaceInternal(state, builder, onCompleteRunnable)
        mUiHandler.post(StartAnimRunnable(animation))
    }

    /**
     * Prepares for a non-user controlled animation from fromState to toState. Preparations include:
     * - Setting interpolators for various animations included in the state transition.
     * - Setting some start values (e.g. scale) for views that are hidden but about to be shown.
     */
    fun prepareForAtomicAnimation(
        fromState: LauncherState, toState: LauncherState,
        builder: AnimatorSetBuilder
    ) {
        toState.prepareForAtomicAnimation(mLauncher, fromState, builder)
    }

    fun createAtomicAnimation(
        fromState: LauncherState, toState: LauncherState,
        builder: AnimatorSetBuilder, @AnimationComponents atomicComponent: Int, duration: Long
    ): AnimatorSet {
        prepareForAtomicAnimation(fromState, toState, builder)
        val config = AnimationConfig()
        config.animComponents = atomicComponent
        config.duration = duration
        for (handler in mLauncher.stateManager.stateHandlers) {
            handler.setStateWithAnimation(toState, builder, config)
        }
        return builder.build()
    }

    /**
     * Creates a [AnimatorPlaybackController] that can be used for a controlled
     * state transition. The UI is force-set to fromState before creating the controller.
     * @param fromState the initial state for the transition.
     * @param state the final state for the transition.
     * @param duration intended duration for normal playback. Use higher duration for better
     * accuracy.
     */
    fun createAnimationToNewWorkspace(
        fromState: LauncherState, state: LauncherState, duration: Long
    ): AnimatorPlaybackController {
        // Since we are creating a state animation to a different state, temporarily prevent state
        // change as part of config reset.
        val originalRestState = mRestState
        mRestState = state
        mConfig.reset()
        mRestState = originalRestState

        for (handler in stateHandlers) {
            handler.setState(fromState)
        }

        return createAnimationToNewWorkspace(state, duration)
    }

    /**
     * Creates a [AnimatorPlaybackController] that can be used for a controlled
     * state transition.
     * @param state the final state for the transition.
     * @param duration intended duration for normal playback. Use higher duration for better
     * accuracy.
     */
    @JvmOverloads
    fun createAnimationToNewWorkspace(
        state: LauncherState, duration: Long,
        @AnimationComponents animComponents: Int = ANIM_ALL
    ): AnimatorPlaybackController {
        return createAnimationToNewWorkspace(
            state, AnimatorSetBuilder(), duration, null,
            animComponents
        )
    }

    fun createAnimationToNewWorkspace(
        state: LauncherState,
        builder: AnimatorSetBuilder, duration: Long, onCancelRunnable: Runnable?,
        @AnimationComponents animComponents: Int
    ): AnimatorPlaybackController {
        mConfig.reset()
        mConfig.userControlled = true
        mConfig.animComponents = animComponents
        mConfig.duration = duration
        val controller = AnimatorPlaybackController.wrap(
            createAnimationToNewWorkspaceInternal(state, builder, null), duration,
            onCancelRunnable
        )
        mConfig.playbackController = controller
        return controller
    }

    protected open fun createAnimationToNewWorkspaceInternal(
        state: LauncherState,
        builder: AnimatorSetBuilder, onCompleteRunnable: Runnable?
    ): AnimatorSet {
        for (handler in stateHandlers) {
            handler.setStateWithAnimation(state, builder, mConfig)
        }

        val animation = builder.build()
        animation.addListener(object : AnimationSuccessListener() {

            override fun onAnimationStart(animation: Animator) {
                // Change the internal state only when the transition actually starts
                onStateTransitionStart(state)
            }

            override fun onAnimationSuccess(animator: Animator) {
                // Run any queued runnables
                onCompleteRunnable?.run()
                onStateTransitionEnd(state)
            }
        })
        mConfig.setAnimation(animation, state)
        return mConfig.mCurrentAnimation!!
    }

    private fun onStateTransitionStart(state: LauncherState) {
        if (this.state !== state) {
            this.state.onStateDisabled(mLauncher)
        }
        this.state = state
        this.state.onStateEnabled(mLauncher)
        mLauncher.onStateSetStart(this.state)

        if (state.disablePageClipping) {
            // Only disable clipping if needed, otherwise leave it as previous value.
            mLauncher.workspace.clipChildren = false
        }
        UiFactory.onLauncherStateOrResumeChanged(mLauncher)

        for (i in mListeners.indices.reversed()) {
            mListeners[i].onStateTransitionStart(state)
        }
    }

    private fun onStateTransitionEnd(state: LauncherState) {
        // Only change the stable states after the transitions have finished
        if (state !== currentStableState) {
            mLastStableState = state.getHistoryForState(currentStableState)
            currentStableState = state
        }

        state.onStateTransitionEnd(mLauncher)
        mLauncher.onStateSetEnd(state)

        if (state === NORMAL) {
            setRestState(null)
        }

        UiFactory.onLauncherStateOrResumeChanged(mLauncher)

        for (i in mListeners.indices.reversed()) {
            mListeners[i].onStateTransitionComplete(state)
        }

        AccessibilityManagerCompat.sendStateEventToTest(mLauncher, state.ordinal)
    }

    fun onWindowFocusChanged() {
        UiFactory.onLauncherStateOrFocusChanged(mLauncher)
    }

    val lastState: LauncherState
        get() = mLastStableState

    fun moveToRestState() {
        if (mConfig.mCurrentAnimation != null && mConfig.userControlled) {
            // The user is doing something. Lets not mess it up
            return
        }
        if (state.disableRestore) {
            goToState(restState)
            // Reset history
            mLastStableState = NORMAL
        }
    }

    val restState: LauncherState
        get() = mRestState ?: NORMAL

    fun setRestState(restState: LauncherState?) {
        mRestState = restState
    }

    /**
     * Cancels the current animation.
     */
    fun cancelAnimation() {
        mConfig.reset()
    }

    fun setCurrentUserControlledAnimation(controller: AnimatorPlaybackController) {
        clearCurrentAnimation()
        setCurrentAnimation(controller.target)
        mConfig.userControlled = true
        mConfig.playbackController = controller
    }

    /**
     * Sets the animation as the current state animation, i.e., canceled when
     * starting another animation and may block some launcher interactions while running.
     *
     * @param childAnimations Set of animations with the new target is controlling.
     */
    fun setCurrentAnimation(anim: AnimatorSet, vararg childAnimations: Animator?) {
        for (childAnim in childAnimations) {
            if (childAnim == null) {
                continue
            }
            if (mConfig.playbackController != null &&
                mConfig.playbackController!!.target === childAnim
            ) {
                clearCurrentAnimation()
                break
            } else if (mConfig.mCurrentAnimation === childAnim) {
                clearCurrentAnimation()
                break
            }
        }
        val reapplyNeeded = mConfig.mCurrentAnimation != null
        cancelAnimation()
        if (reapplyNeeded) {
            reapplyState()
            // Dispatch on transition end, so that any transient property is cleared.
            onStateTransitionEnd(state)
        }
        mConfig.setAnimation(anim, null)
    }

    private fun cancelAllStateElementAnimation() {
        val animators = mStateElementAnimators ?: return
        for (animator in animators) {
            animator?.cancel()
        }
    }

    /**
     * Cancels a currently running gesture animation
     */
    fun cancelStateElementAnimation(index: Int) {
        val animators = mStateElementAnimators ?: return
        animators[index]?.cancel()
    }

    fun createStateElementAnimation(index: Int, vararg values: Float): Animator {
        cancelStateElementAnimation(index)
        val latm = mLauncher.appTransitionManager
        var animators = mStateElementAnimators
        if (animators == null) {
            animators = arrayOfNulls(latm.stateElementAnimationsCount)
            mStateElementAnimators = animators
        }
        val anim = latm.createStateElementAnimation(index, *values)
        animators[index] = anim
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                animators[index] = null
            }
        })
        return anim
    }

    private fun clearCurrentAnimation() {
        val current = mConfig.mCurrentAnimation
        if (current != null) {
            current.removeListener(mConfig)
            mConfig.mCurrentAnimation = null
        }
        mConfig.playbackController = null
    }

    private inner class StartAnimRunnable(private val mAnim: AnimatorSet) : Runnable {

        override fun run() {
            if (mConfig.mCurrentAnimation !== mAnim) {
                return
            }
            mAnim.start()
        }
    }

    open class AnimationConfig : AnimatorListenerAdapter() {
        @JvmField var duration: Long = 0
        @JvmField var userControlled = false
        @JvmField var playbackController: AnimatorPlaybackController? = null
        @AnimationComponents
        @JvmField var animComponents = ANIM_ALL
        private var mPropertySetter: PropertySetter? = null

        internal var mCurrentAnimation: AnimatorSet? = null
        internal var mTargetState: LauncherState? = null
        // Id to keep track of config changes, to tie an animation with the corresponding request
        internal var mChangeId = 0

        /**
         * Cancels the current animation and resets config variables.
         */
        fun reset() {
            duration = 0
            userControlled = false
            animComponents = ANIM_ALL
            mPropertySetter = null
            mTargetState = null

            val controller = playbackController
            if (controller != null) {
                controller.animationPlayer.cancel()
                controller.dispatchOnCancel()
            } else if (mCurrentAnimation != null) {
                mCurrentAnimation!!.setDuration(0)
                mCurrentAnimation!!.cancel()
            }

            mCurrentAnimation = null
            playbackController = null
            mChangeId++
        }

        fun getPropertySetter(builder: AnimatorSetBuilder): PropertySetter {
            var setter = mPropertySetter
            if (setter == null) {
                setter = if (duration == 0L) NO_ANIM_PROPERTY_SETTER
                else AnimatedPropertySetter(duration, builder)
                mPropertySetter = setter
            }
            return setter
        }

        override fun onAnimationEnd(animation: Animator) {
            if (playbackController != null && playbackController!!.target === animation) {
                playbackController = null
            }
            if (mCurrentAnimation === animation) {
                mCurrentAnimation = null
            }
        }

        fun setAnimation(animation: AnimatorSet, targetState: LauncherState?) {
            mCurrentAnimation = animation
            mTargetState = targetState
            animation.addListener(this)
        }

        fun playAtomicOverviewScaleComponent(): Boolean {
            return (animComponents and ATOMIC_OVERVIEW_SCALE_COMPONENT) != 0
        }

        fun playAtomicOverviewPeekComponent(): Boolean {
            return (animComponents and ATOMIC_OVERVIEW_PEEK_COMPONENT) != 0
        }

        fun playNonAtomicComponent(): Boolean {
            return (animComponents and NON_ATOMIC_COMPONENT) != 0
        }
    }

    interface StateHandler {

        /**
         * Updates the UI to {@param state} without any animations
         */
        fun setState(state: LauncherState)

        /**
         * Sets the UI to {@param state} by animating any changes.
         */
        fun setStateWithAnimation(
            toState: LauncherState,
            builder: AnimatorSetBuilder, config: AnimationConfig
        )
    }

    interface StateListener {

        fun onStateTransitionStart(toState: LauncherState)

        fun onStateTransitionComplete(finalState: LauncherState)
    }

    companion object {
        const val TAG = "StateManager"

        const val NON_ATOMIC_COMPONENT = 1 shl 0
        const val ATOMIC_OVERVIEW_SCALE_COMPONENT = 1 shl 1
        const val ATOMIC_OVERVIEW_PEEK_COMPONENT = 1 shl 2

        const val ANIM_ALL = NON_ATOMIC_COMPONENT or ATOMIC_OVERVIEW_SCALE_COMPONENT or
                ATOMIC_OVERVIEW_PEEK_COMPONENT
    }
}
