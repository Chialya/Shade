/**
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
package com.android.launcher3.util

import android.os.Process
import android.view.View
import android.view.View.OnAttachStateChangeListener
import android.view.ViewTreeObserver.OnDrawListener
import com.android.launcher3.Launcher
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import java.util.concurrent.Executor

/**
 * An executor which runs all the tasks after the first onDraw is called on the target view.
 */
open class ViewOnDrawExecutor : Executor, OnDrawListener, Runnable, OnAttachStateChangeListener {

    private val mTasks = ArrayList<Runnable>()

    private var mLauncher: Launcher? = null
    private var mAttachedView: View? = null
    private var mCompleted = false

    private var mLoadAnimationCompleted = false
    private var mFirstDrawCompleted = false

    fun attachTo(launcher: Launcher) {
        attachTo(launcher, launcher.getWorkspace(), true /* waitForLoadAnimation */)
    }

    fun attachTo(launcher: Launcher, attachedView: View, waitForLoadAnimation: Boolean) {
        mLauncher = launcher
        mAttachedView = attachedView
        attachedView.addOnAttachStateChangeListener(this)
        if (!waitForLoadAnimation) {
            mLoadAnimationCompleted = true
        }

        if (attachedView.isAttachedToWindow) {
            attachObserver()
        }
    }

    private fun attachObserver() {
        if (!mCompleted) {
            mAttachedView!!.viewTreeObserver.addOnDrawListener(this)
        }
    }

    override fun execute(command: Runnable) {
        mTasks.add(command)
        MODEL_EXECUTOR.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
    }

    override fun onViewAttachedToWindow(v: View) {
        attachObserver()
    }

    override fun onViewDetachedFromWindow(v: View) {}

    override fun onDraw() {
        mFirstDrawCompleted = true
        mAttachedView!!.post(this)
    }

    fun onLoadAnimationCompleted() {
        mLoadAnimationCompleted = true
        mAttachedView?.post(this)
    }

    override fun run() {
        // Post the pending tasks after both onDraw and onLoadAnimationCompleted have been called.
        if (mLoadAnimationCompleted && mFirstDrawCompleted && !mCompleted) {
            runAllTasks()
        }
    }

    fun markCompleted() {
        mTasks.clear()
        mCompleted = true
        mAttachedView?.let {
            it.viewTreeObserver.removeOnDrawListener(this)
            it.removeOnAttachStateChangeListener(this)
        }
        mLauncher?.clearPendingExecutor(this)
        MODEL_EXECUTOR.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
    }

    protected open fun isCompleted(): Boolean = mCompleted

    protected open fun runAllTasks() {
        for (r in mTasks) {
            r.run()
        }
        markCompleted()
    }
}
