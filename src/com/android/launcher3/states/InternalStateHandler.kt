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
package com.android.launcher3.states

import android.content.Intent
import android.os.Binder
import android.os.Bundle
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.lang.ref.WeakReference

/**
 * Utility class to sending state handling logic to Launcher from within the same process.
 *
 * Extending [Binder] ensures that the platform maintains a single instance of each object
 * which allows this object to safely navigate the system process.
 */
abstract class InternalStateHandler : Binder() {

    /**
     * Initializes the handler when the launcher is ready.
     * @return true if the handler wants to stay alive.
     */
    protected abstract fun init(launcher: Launcher, alreadyOnHome: Boolean): Boolean

    fun addToIntent(intent: Intent): Intent {
        val extras = Bundle()
        extras.putBinder(EXTRA_STATE_HANDLER, this)
        intent.putExtras(extras)
        return intent
    }

    fun initWhenReady() {
        sScheduler.schedule(this)
    }

    open fun clearReference(): Boolean = sScheduler.clearReference(this)

    // Bridge so the scheduler and the static helpers can call the protected init().
    private fun callInit(launcher: Launcher, alreadyOnHome: Boolean): Boolean =
        init(launcher, alreadyOnHome)

    private class Scheduler : Runnable {

        private var mPendingHandler = WeakReference<InternalStateHandler?>(null)

        fun schedule(handler: InternalStateHandler) {
            synchronized(this) {
                mPendingHandler = WeakReference(handler)
            }
            MAIN_EXECUTOR.execute(this)
        }

        override fun run() {
            val app = LauncherAppState.getInstanceNoCreate() ?: return
            val cb = app.model.callback
            if (cb !is Launcher) {
                return
            }
            initIfPending(cb, cb.isStarted)
        }

        fun initIfPending(launcher: Launcher, alreadyOnHome: Boolean): Boolean {
            val pendingHandler = mPendingHandler.get()
            if (pendingHandler != null) {
                if (!pendingHandler.callInit(launcher, alreadyOnHome)) {
                    clearReference(pendingHandler)
                }
                return true
            }
            return false
        }

        fun clearReference(handler: InternalStateHandler): Boolean {
            synchronized(this) {
                if (mPendingHandler.get() === handler) {
                    mPendingHandler.clear()
                    return true
                }
                return false
            }
        }

        fun hasPending(): Boolean = mPendingHandler.get() != null
    }

    companion object {
        const val EXTRA_STATE_HANDLER = "launcher.state_handler"

        private val sScheduler = Scheduler()

        @JvmStatic
        fun hasPending(): Boolean = sScheduler.hasPending()

        @JvmStatic
        fun handleCreate(launcher: Launcher, intent: Intent?): Boolean =
            handleIntent(launcher, intent, false, false)

        @JvmStatic
        fun handleNewIntent(launcher: Launcher, intent: Intent?, alreadyOnHome: Boolean): Boolean =
            handleIntent(launcher, intent, alreadyOnHome, true)

        private fun handleIntent(
            launcher: Launcher, intent: Intent?, alreadyOnHome: Boolean, explicitIntent: Boolean
        ): Boolean {
            var result = false
            val extras = intent?.extras
            if (extras != null) {
                val stateBinder = extras.getBinder(EXTRA_STATE_HANDLER)
                if (stateBinder is InternalStateHandler) {
                    if (!stateBinder.callInit(launcher, alreadyOnHome)) {
                        intent.extras?.remove(EXTRA_STATE_HANDLER)
                    }
                    result = true
                }
            }
            if (!result && !explicitIntent) {
                result = sScheduler.initIfPending(launcher, alreadyOnHome)
            }
            return result
        }
    }
}
