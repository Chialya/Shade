/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.launcher3.testing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Bitmap.Config.ARGB_8888
import android.graphics.Color
import android.os.Bundle
import android.os.Debug
import com.android.launcher3.DeviceProfile
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.ResourceBasedOverride
import java.util.LinkedList
import java.util.concurrent.ExecutionException

open class TestInformationHandler : ResourceBasedOverride {

    @JvmField protected var mContext: Context? = null
    @JvmField protected var mDeviceProfile: DeviceProfile? = null
    @JvmField protected var mLauncherAppState: LauncherAppState? = null
    @JvmField protected var mLauncher: Launcher? = null

    open fun init(context: Context?) {
        mContext = context
        mDeviceProfile = InvariantDeviceProfile.INSTANCE.get(context).getDeviceProfile(context)
        val appState = LauncherAppState.getInstanceNoCreate()
        mLauncherAppState = appState
        mLauncher = if (appState != null) appState.getModel().getCallback() as Launcher? else null
    }

    open fun call(method: String?): Bundle? {
        val response = Bundle()
        when (method) {
            TestProtocol.REQUEST_ALL_APPS_TO_OVERVIEW_SWIPE_HEIGHT -> {
                val launcher = mLauncher ?: return null

                val progress = (LauncherState.OVERVIEW.getVerticalProgress(launcher)
                        - LauncherState.ALL_APPS.getVerticalProgress(launcher))
                val distance = launcher.getAllAppsController().getShiftRange() * progress
                response.putInt(TestProtocol.TEST_INFO_RESPONSE_FIELD, distance.toInt())
            }

            TestProtocol.REQUEST_HOME_TO_ALL_APPS_SWIPE_HEIGHT -> {
                val launcher = mLauncher ?: return null

                val progress = (LauncherState.NORMAL.getVerticalProgress(launcher)
                        - LauncherState.ALL_APPS.getVerticalProgress(launcher))
                val distance = launcher.getAllAppsController().getShiftRange() * progress
                response.putInt(TestProtocol.TEST_INFO_RESPONSE_FIELD, distance.toInt())
            }

            TestProtocol.REQUEST_IS_LAUNCHER_INITIALIZED -> {
                response.putBoolean(TestProtocol.TEST_INFO_RESPONSE_FIELD,
                    isLauncherInitialized())
            }

            TestProtocol.REQUEST_ENABLE_DEBUG_TRACING -> TestProtocol.sDebugTracing = true

            TestProtocol.REQUEST_DISABLE_DEBUG_TRACING -> TestProtocol.sDebugTracing = false

            TestProtocol.REQUEST_FREEZE_APP_LIST -> MAIN_EXECUTOR.execute {
                mLauncher!!.getAppsView().getAppsStore().enableDeferUpdates(
                    AllAppsStore.DEFER_UPDATES_TEST)
            }

            TestProtocol.REQUEST_UNFREEZE_APP_LIST -> MAIN_EXECUTOR.execute {
                mLauncher!!.getAppsView().getAppsStore().disableDeferUpdates(
                    AllAppsStore.DEFER_UPDATES_TEST)
            }

            TestProtocol.REQUEST_APP_LIST_FREEZE_FLAGS -> {
                try {
                    val deferUpdatesFlags: Int = MAIN_EXECUTOR.submit<Int> {
                        mLauncher!!.getAppsView().getAppsStore().getDeferUpdatesFlags()
                    }.get()
                    response.putInt(TestProtocol.TEST_INFO_RESPONSE_FIELD, deferUpdatesFlags)
                } catch (e: ExecutionException) {
                    throw RuntimeException(e)
                } catch (e: InterruptedException) {
                    throw RuntimeException(e)
                }
            }

            TestProtocol.REQUEST_TOTAL_PSS_KB -> {
                val mem = Debug.MemoryInfo()
                Debug.getMemoryInfo(mem)
                response.putInt(TestProtocol.TEST_INFO_RESPONSE_FIELD, mem.getTotalPss())
            }

            TestProtocol.REQUEST_JAVA_LEAK -> {
                val leaks = mLeaks ?: LinkedList<Any>().also { mLeaks = it }

                // Allocate and dirty the memory.
                val leakSize = 1024 * 1024
                val bytes = ByteArray(leakSize)
                var i = 0
                while (i < leakSize) {
                    bytes[i] = (i % 256).toByte()
                    i += 239
                }
                leaks.add(bytes)
            }

            TestProtocol.REQUEST_NATIVE_LEAK -> {
                val leaks = mLeaks ?: LinkedList<Any>().also { mLeaks = it }

                // Allocate and dirty a bitmap.
                val bitmap = Bitmap.createBitmap(512, 512, ARGB_8888)
                bitmap.eraseColor(Color.RED)
                leaks.add(bitmap)
            }

            TestProtocol.REQUEST_ICON_HEIGHT -> {
                response.putInt(TestProtocol.TEST_INFO_RESPONSE_FIELD,
                    mDeviceProfile!!.allAppsCellHeightPx)
            }
        }
        return response
    }

    protected open fun isLauncherInitialized(): Boolean {
        val model = LauncherAppState.getInstance(mContext).getModel()
        return model.getCallback() == null || model.isModelLoaded()
    }

    companion object {
        private var mLeaks: LinkedList<Any>? = null

        @JvmStatic
        fun newInstance(context: Context): TestInformationHandler {
            return ResourceBasedOverride.Overrides.getObject(TestInformationHandler::class.java,
                context, R.string.test_information_handler_class)
        }
    }
}
