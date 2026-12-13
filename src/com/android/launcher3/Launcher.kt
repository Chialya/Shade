/*
 * Copyright (C) 2008 The Android Open Source Project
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
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.TargetApi
import android.app.ActivityOptions
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.SharedPreferences
import android.content.pm.ActivityInfo.CONFIG_ORIENTATION
import android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabase
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.Process
import android.os.StrictMode
import android.text.TextUtils
import android.text.method.TextKeyListener
import android.util.Log
import android.util.SparseArray
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityEvent
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.annotation.VisibleForTesting
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_ALL
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_REBIND_SAFE
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_SNACKBAR
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.LauncherAnimUtils.SPRING_LOADED_EXIT_DELAY
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherState.Companion.OVERVIEW_PEEK
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate
import com.android.launcher3.allapps.AllAppsContainerView
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.AllAppsTransitionController
import com.android.launcher3.allapps.DiscoveryBounce
import com.android.launcher3.anim.PropertyListBuilder
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.compat.LauncherAppsCompatVO
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.dot.DotInfo
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.DragLayer.Companion.ALPHA_INDEX_LAUNCHER_LOAD
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.folder.FolderGridOrganizer
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.folder.FolderNameProvider
import com.android.launcher3.graphics.RotationMode
import com.android.launcher3.icons.IconCache
import com.android.launcher3.keyboard.CustomActionsPopup
import com.android.launcher3.keyboard.ViewGroupFocusHelper
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.AppLaunchTracker
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.model.ModelWriter
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.notification.NotificationListenerProxy
import com.android.launcher3.popup.PopupContainerWithArrow
import com.android.launcher3.popup.PopupDataProvider
import com.android.launcher3.qsb.QsbContainerView
import com.android.launcher3.states.InternalStateHandler
import com.android.launcher3.states.RotationHelper
import com.android.launcher3.states.RotationHelper.Companion.REQUEST_NONE
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.util.ActivityResultInfo
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.MultiValueAlpha
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.PendingRequestArgs
import com.android.launcher3.util.RaceConditionTracker
import com.android.launcher3.util.RaceConditionTracker.ENTER
import com.android.launcher3.util.RaceConditionTracker.EXIT
import com.android.launcher3.util.ShortcutUtil
import com.android.launcher3.util.SystemUiController
import com.android.launcher3.util.Themes
import com.android.launcher3.util.TraceHelper
import com.android.launcher3.util.UiThreadHelper
import com.android.launcher3.util.ViewOnDrawExecutor
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.OptionsPopupView
import com.android.launcher3.views.ScrimView
import com.android.launcher3.widget.LauncherAppWidgetHostView
import com.android.launcher3.widget.PendingAddShortcutInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.PendingAppWidgetHostView
import com.android.launcher3.widget.WidgetAddFlowHandler
import com.android.launcher3.widget.WidgetHostViewLoader
import com.android.launcher3.widget.WidgetListRowEntry
import com.android.launcher3.widget.WidgetsFullSheet
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.function.Predicate
import kotlin.math.min

/**
 * Default launcher application.
 */
open class Launcher : BaseDraggingActivity(), LauncherExterns, Callbacks,
    LauncherProviderChangeListener, InvariantDeviceProfile.OnIDPChangeListener {

    private lateinit var mStateManager: LauncherStateManager

    private lateinit var mAppTransitionManager: LauncherAppTransitionManager
    private lateinit var mOldConfig: Configuration

    private lateinit var mWorkspace: Workspace
    private lateinit var mLauncherView: View
    private lateinit var mDragLayer: DragLayer
    private lateinit var mDragController: DragController

    private lateinit var mAppWidgetManager: AppWidgetManagerCompat
    private lateinit var mAppWidgetHost: LauncherAppWidgetHost

    private val mTmpAddItemCellCoordinates = kotlin.IntArray(2)

    private var mHotseat: Hotseat? = null

    private lateinit var mDropTargetBar: DropTargetBar

    // Main container view for the all apps screen.
    private lateinit var mAppsView: AllAppsContainerView
    private lateinit var mAllAppsController: AllAppsTransitionController

    // Scrim view for the all apps and overview state.
    private lateinit var mScrimView: ScrimView

    // UI and state for the overview panel
    private var mOverviewPanel: View? = null

    private var mWorkspaceLoading = true

    private val mOnResumeCallbacks = ArrayList<OnResumeCallback>()

    private var mPendingExecutor: ViewOnDrawExecutor? = null

    private lateinit var mModel: LauncherModel
    private lateinit var mModelWriter: ModelWriter
    private lateinit var mIconCache: IconCache
    private lateinit var mAccessibilityDelegate: LauncherAccessibilityDelegate

    private lateinit var mPopupDataProvider: PopupDataProvider

    private var mSynchronouslyBoundPage = PagedView.INVALID_PAGE

    // We only want to get the SharedPreferences once since it does an FS stat each time we get
    // it from the context.
    private lateinit var mSharedPrefs: SharedPreferences

    // Activity result which needs to be processed after workspace has loaded.
    private var mPendingActivityResult: ActivityResultInfo? = null

    /**
     * Holds extra information required to handle a result from an external call, like
     * [startActivityForResult] or [requestPermissions]
     */
    private var mPendingRequestArgs: PendingRequestArgs? = null

    // Request id for any pending activity result
    private var mPendingActivityRequestCode = -1

    @JvmField
    var mFocusHandler: ViewGroupFocusHelper? = null

    private lateinit var mRotationHelper: RotationHelper
    private var mCancelTouchController: Runnable? = null

    @JvmField
    val mHandler = Handler(Looper.getMainLooper())
    private val mHandleDeferredResume = Runnable { handleDeferredResume() }
    private var mDeferredResumePending = false

    private var mCurrentAssistantVisibility = 0f

    private var mStableDeviceProfile: DeviceProfile? = null
    private var mRotationMode = RotationMode.NORMAL

    private var mLauncherCallbacks: LauncherCallbacks? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        RaceConditionTracker.onEvent(ON_CREATE_EVT, ENTER)
        if (DEBUG_STRICT_MODE) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()   // or .detectAll() for all detectable problems
                .penaltyLog()
                .build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .penaltyLog()
                .penaltyDeath()
                .build())
        }
        TraceHelper.beginSection("Launcher-onCreate")

        super.onCreate(savedInstanceState)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT) { onBackInvoked() }
        TraceHelper.partitionSection("Launcher-onCreate", "super call")

        val app = LauncherAppState.getInstance(this)
        mOldConfig = Configuration(resources.configuration)
        mModel = app.setLauncher(this)
        mRotationHelper = RotationHelper(this)
        val idp = app.invariantDeviceProfile
        initDeviceProfile(idp)
        idp.addOnChangeListener(this)
        mSharedPrefs = Utilities.getPrefs(this)
        mIconCache = app.iconCache
        mAccessibilityDelegate = LauncherAccessibilityDelegate(this)

        mDragController = DragController(this)
        mAllAppsController = AllAppsTransitionController(this)
        mStateManager = LauncherStateManager(this)
        UiFactory.onCreate(this)

        mAppWidgetManager = AppWidgetManagerCompat.getInstance(this)
        mAppWidgetHost = LauncherAppWidgetHost(this) { appWidgetId ->
            workspace.removeWidget(appWidgetId)
        }
        mAppWidgetHost.startListening()

        mLauncherView = LayoutInflater.from(this).inflate(R.layout.launcher, null)

        setupViews()
        mPopupDataProvider = PopupDataProvider(this)
        NotificationListenerProxy.INSTANCE.add(mPopupDataProvider)

        mAppTransitionManager = LauncherAppTransitionManager.newInstance(this)

        val internalStateHandled = InternalStateHandler.handleCreate(this, intent)
        if (internalStateHandled) {
            // InternalStateHandler has already set the appropriate state.
            // We dont need to do anything.
            savedInstanceState?.remove(RUNTIME_STATE)
        }
        restoreState(savedInstanceState)
        mStateManager.reapplyState()

        // We only load the page synchronously if the user rotates (or triggers a
        // configuration change) while launcher is in the foreground
        var currentScreen = PagedView.INVALID_RESTORE_PAGE
        if (savedInstanceState != null) {
            currentScreen = savedInstanceState.getInt(RUNTIME_STATE_CURRENT_SCREEN, currentScreen)
        }

        if (!mModel.startLoader(currentScreen)) {
            if (!internalStateHandled) {
                // If we are not binding synchronously, show a fade in animation when
                // the first page bind completes.
                mDragLayer.getAlphaProperty(ALPHA_INDEX_LAUNCHER_LOAD).value = 0f
            }
        } else {
            // Pages bound synchronously.
            mWorkspace.setCurrentPage(currentScreen)

            setWorkspaceLoading(true)
        }

        // For handling default keys
        setDefaultKeyMode(DEFAULT_KEYS_SEARCH_LOCAL)

        setContentView(mLauncherView)
        rootView.dispatchInsets()

        // Listen for broadcasts
        registerReceiver(mScreenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        systemUiController.updateUiState(SystemUiController.UI_STATE_BASE_WINDOW,
            Themes.getAttrBoolean(this, R.attr.isWorkspaceDarkText))

        mLauncherCallbacks?.onCreate(savedInstanceState)
        mRotationHelper.initialize()

        TraceHelper.endSection("Launcher-onCreate")
        RaceConditionTracker.onEvent(ON_CREATE_EVT, EXIT)
        mStateManager.addStateListener(object : LauncherStateManager.StateListener {
            override fun onStateTransitionStart(toState: LauncherState) {}

            override fun onStateTransitionComplete(finalState: LauncherState) {
                val alpha = 1f - mCurrentAssistantVisibility
                if (finalState === NORMAL) {
                    mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
                } else if (finalState === OVERVIEW || finalState === OVERVIEW_PEEK) {
                    mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
                    mScrimView.getAlphaProperty(SCRIM_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
                } else {
                    mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = 1f
                    mScrimView.getAlphaProperty(SCRIM_VIEW_ALPHA_CHANNEL_INDEX).value = 1f
                }
            }
        })
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        UiFactory.onEnterAnimationComplete(this)
        mAllAppsController.highlightWorkTabIfNecessary()
        mRotationHelper.setCurrentTransitionRequest(REQUEST_NONE)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        val diff = newConfig.diff(mOldConfig)

        if ((diff and (CONFIG_ORIENTATION or CONFIG_SCREEN_SIZE)) != 0) {
            onIdpChanged(mDeviceProfile.inv)
        }

        mOldConfig.setTo(newConfig)
        UiFactory.onLauncherStateOrResumeChanged(this)
        super.onConfigurationChanged(newConfig)
    }

    fun reload() {
        onIdpChanged(mDeviceProfile.inv)
    }

    private fun supportsFakeLandscapeUI(): Boolean =
        BaseFlags.FAKE_LANDSCAPE_UI.get() && !mRotationHelper.homeScreenCanRotate()

    override fun reapplyUi() {
        reapplyUi(true /* cancelCurrentAnimation */)
    }

    fun reapplyUi(cancelCurrentAnimation: Boolean) {
        if (supportsFakeLandscapeUI()) {
            mRotationMode = if (mStableDeviceProfile == null)
                RotationMode.NORMAL else UiFactory.getRotationMode(mDeviceProfile)
        }
        rootView.dispatchInsets()
        stateManager.reapplyState(cancelCurrentAnimation)
    }

    override fun rebindModel() {
        val currentPage = mWorkspace.nextPage
        if (mModel.startLoader(currentPage)) {
            mWorkspace.setCurrentPage(currentPage)
            setWorkspaceLoading(true)
        }
    }

    override fun onIdpChanged(changeFlags: Int, idp: InvariantDeviceProfile) {
        onIdpChanged(idp)
    }

    private fun onIdpChanged(idp: InvariantDeviceProfile) {
        val oldWallpaperProfile = wallpaperDeviceProfile
        initDeviceProfile(idp)
        dispatchDeviceProfileChanged()
        reapplyUi()
        mDragLayer.recreateControllers()

        // Close views that are not safe for rebind (previously done by calling
        // onSaveInstanceState, which would now also stop the androidx fragments).
        AbstractFloatingView.closeOpenViews(this, false, TYPE_ALL and TYPE_REBIND_SAFE.inv())
        finishAutoCancelActionMode()
        if (oldWallpaperProfile !== wallpaperDeviceProfile) {
            rebindModel()
        }
    }

    fun onAssistantVisibilityChanged(visibility: Float) {
        mCurrentAssistantVisibility = visibility
        val alpha = 1f - visibility
        val state = mStateManager.state
        if (state === NORMAL) {
            mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
        } else if (state === OVERVIEW || state === OVERVIEW_PEEK) {
            mAppsView.getAlphaProperty(APPS_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
            mScrimView.getAlphaProperty(SCRIM_VIEW_ALPHA_CHANNEL_INDEX).value = alpha
        }
    }

    private fun initDeviceProfile(idp: InvariantDeviceProfile) {
        // Load configuration-specific DeviceProfile
        mDeviceProfile = idp.getDeviceProfile(this)
        if (isInMultiWindowMode) {
            // Note: The multi-window size can't rely on our cached DefaultDisplay since it is
            // the app window size, excluding the navigation bar and display cutout.
            val windowMetrics = windowManager.currentWindowMetrics
            val windowInsets = windowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
            val windowBounds = windowMetrics.bounds
            val mwSize = Point(
                windowBounds.width() - windowInsets.left - windowInsets.right,
                windowBounds.height() - windowInsets.top - windowInsets.bottom)
            mDeviceProfile = mDeviceProfile.getMultiWindowProfile(this, mwSize)
        }

        if (supportsFakeLandscapeUI() && mDeviceProfile.isVerticalBarLayout) {
            mStableDeviceProfile = mDeviceProfile.inv.portraitProfile
            mRotationMode = UiFactory.getRotationMode(mDeviceProfile)
        } else {
            mStableDeviceProfile = null
            mRotationMode = RotationMode.NORMAL
        }

        mRotationHelper.updateRotationAnimation()
        onDeviceProfileInitiated()
        mModelWriter = mModel.getWriter(wallpaperDeviceProfile.isVerticalBarLayout, true)
    }

    fun updateInsets(insets: Rect) {
        mDeviceProfile.updateInsets(insets)
        val stable = mStableDeviceProfile
        if (stable != null) {
            val r = stable.insets
            mRotationMode.mapInsets(this, insets, r)
            stable.updateInsets(r)
        }
    }

    override val rotationMode: RotationMode
        get() = mRotationMode

    /**
     * Device profile to be used by UI elements which are shown directly on top of the wallpaper
     * and whose presentation is tied to the wallpaper (and physical device) and not the activity
     * configuration.
     */
    override val wallpaperDeviceProfile: DeviceProfile
        get() = mStableDeviceProfile ?: mDeviceProfile

    val rotationHelper: RotationHelper
        get() = mRotationHelper

    val stateManager: LauncherStateManager
        get() = mStateManager

    open val folderNameProvider: FolderNameProvider
        get() = FolderNameProvider()

    override fun <T : View?> findViewById(id: Int): T = mLauncherView.findViewById<T>(id)

    override fun onAppWidgetHostReset() {
        if (::mAppWidgetHost.isInitialized) {
            mAppWidgetHost.startListening()
        }
    }

    /**
     * Call this after onCreate to set or clear overlay.
     */
    override fun setLauncherOverlay(overlay: LauncherOverlay?) {
        overlay?.setOverlayCallbacks(LauncherOverlayCallbacksImpl())
        mWorkspace.setLauncherOverlay(overlay)
    }

    override fun setLauncherCallbacks(callbacks: LauncherCallbacks?): Boolean {
        mLauncherCallbacks = callbacks
        return true
    }

    override fun onLauncherProviderChanged() {
        mLauncherCallbacks?.onLauncherProviderChange()
    }

    // We prevent dragging when we are loading the workspace as it is possible to pick up a view
    // that is subsequently removed from the workspace in startBinding().
    val isDraggingEnabled: Boolean
        get() = !isWorkspaceLoading

    val popupDataProvider: PopupDataProvider
        get() = mPopupDataProvider

    override fun getDotInfoForItem(info: ItemInfo?): DotInfo? =
        mPopupDataProvider.getDotInfoForItem(info!!)

    override fun invalidateParent(info: ItemInfo?) {
        if (info != null && info.container >= 0) {
            val folderIcon = workspace.getHomescreenIconByItemId(info.container)
            if (folderIcon is FolderIcon && folderIcon.tag is FolderInfo) {
                if (FolderGridOrganizer(deviceProfile.inv)
                        .setFolderInfo(folderIcon.tag as FolderInfo)
                        .isItemInPreview(info.rank)) {
                    folderIcon.invalidate()
                }
            }
        }
    }

    /**
     * Returns whether we should delay spring loaded mode -- for shortcuts and widgets that have
     * a configuration step, this allows the proper animations to run after other transitions.
     */
    private fun completeAdd(
        requestCode: Int, intent: Intent?, appWidgetId: Int, info: PendingRequestArgs
    ): Int {
        var screenId = info.screenId
        if (info.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
            // When the screen id represents an actual screen (as opposed to a rank) we make sure
            // that the drop page actually exists.
            screenId = ensurePendingDropLayoutExists(info.screenId)
        }

        when (requestCode) {
            REQUEST_CREATE_SHORTCUT ->
                completeAddShortcut(intent, info.container, screenId, info.cellX, info.cellY, info)
            REQUEST_CREATE_APPWIDGET -> completeAddAppWidget(appWidgetId, info, null, null)
            REQUEST_RECONFIGURE_APPWIDGET ->
                completeRestoreAppWidget(appWidgetId, LauncherAppWidgetInfo.RESTORE_COMPLETED)
            REQUEST_BIND_PENDING_APPWIDGET -> {
                val widgetId = appWidgetId
                val widgetInfo =
                    completeRestoreAppWidget(widgetId, LauncherAppWidgetInfo.FLAG_UI_NOT_READY)
                if (widgetInfo != null) {
                    // Since the view was just bound, also launch the configure activity if needed
                    val provider = mAppWidgetManager.getLauncherAppWidgetInfo(widgetId)
                    if (provider != null) {
                        WidgetAddFlowHandler(provider)
                            .startConfigActivity(this, widgetInfo, REQUEST_RECONFIGURE_APPWIDGET)
                    }
                }
            }
        }

        return screenId
    }

    private fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (isWorkspaceLoading) {
            // process the result once the workspace has loaded.
            mPendingActivityResult = ActivityResultInfo(requestCode, resultCode, data)
            return
        }
        mPendingActivityResult = null

        // Reset the startActivity waiting flag
        val requestArgs = mPendingRequestArgs
        setWaitingForResult(null)
        if (requestArgs == null) {
            return
        }

        val pendingAddWidgetId = requestArgs.widgetId

        val exitSpringLoaded = Runnable {
            mStateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())
        }

        if (requestCode == REQUEST_BIND_APPWIDGET) {
            // This is called only if the user did not previously have permissions to bind widgets
            val appWidgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
            if (resultCode == RESULT_CANCELED) {
                completeTwoStageWidgetDrop(RESULT_CANCELED, appWidgetId, requestArgs)
                mWorkspace.removeExtraEmptyScreenDelayed(true, exitSpringLoaded,
                    ON_ACTIVITY_RESULT_ANIMATION_DELAY, false)
            } else if (resultCode == RESULT_OK) {
                addAppWidgetImpl(appWidgetId, requestArgs, null,
                    requestArgs.widgetHandler!!, ON_ACTIVITY_RESULT_ANIMATION_DELAY)
            }
            return
        }

        val isWidgetDrop = requestCode == REQUEST_PICK_APPWIDGET ||
                requestCode == REQUEST_CREATE_APPWIDGET

        // We have special handling for widgets
        if (isWidgetDrop) {
            val widgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
            val appWidgetId = if (widgetId < 0) pendingAddWidgetId else widgetId

            val result: Int
            if (appWidgetId < 0 || resultCode == RESULT_CANCELED) {
                Log.e(TAG, "Error: appWidgetId (EXTRA_APPWIDGET_ID) was not " +
                        "returned from the widget configuration activity.")
                result = RESULT_CANCELED
                completeTwoStageWidgetDrop(result, appWidgetId, requestArgs)
                val onComplete = Runnable { stateManager.goToState(NORMAL) }

                mWorkspace.removeExtraEmptyScreenDelayed(true, onComplete,
                    ON_ACTIVITY_RESULT_ANIMATION_DELAY, false)
            } else {
                if (requestArgs.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                    // When the screen id represents an actual screen (as opposed to a rank)
                    // we make sure that the drop page actually exists.
                    requestArgs.screenId = ensurePendingDropLayoutExists(requestArgs.screenId)
                }
                val dropLayout = mWorkspace.getScreenWithId(requestArgs.screenId)!!

                dropLayout.setDropPending(true)
                val onComplete = Runnable {
                    completeTwoStageWidgetDrop(resultCode, appWidgetId, requestArgs)
                    dropLayout.setDropPending(false)
                }
                mWorkspace.removeExtraEmptyScreenDelayed(true, onComplete,
                    ON_ACTIVITY_RESULT_ANIMATION_DELAY, false)
            }
            return
        }

        if (requestCode == REQUEST_RECONFIGURE_APPWIDGET ||
            requestCode == REQUEST_BIND_PENDING_APPWIDGET) {
            if (resultCode == RESULT_OK) {
                // Update the widget view.
                completeAdd(requestCode, data, pendingAddWidgetId, requestArgs)
            }
            // Leave the widget in the pending state if the user canceled the configure.
            return
        }

        if (requestCode == REQUEST_CREATE_SHORTCUT) {
            // Handle custom shortcuts created using ACTION_CREATE_SHORTCUT.
            if (resultCode == RESULT_OK && requestArgs.container != ItemInfo.NO_ID) {
                completeAdd(requestCode, data, -1, requestArgs)
                mWorkspace.removeExtraEmptyScreenDelayed(true, exitSpringLoaded,
                    ON_ACTIVITY_RESULT_ANIMATION_DELAY, false)
            } else if (resultCode == RESULT_CANCELED) {
                mWorkspace.removeExtraEmptyScreenDelayed(true, exitSpringLoaded,
                    ON_ACTIVITY_RESULT_ANIMATION_DELAY, false)
            }
        }
        mDragLayer.clearAnimatedView()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        mPendingActivityRequestCode = -1
        // Results of requests made with registerForActivityResult (e.g. the QSB widget bind).
        if (activityResultRegistry.dispatchResult(requestCode, resultCode, data)) {
            return
        }
        handleActivityResult(requestCode, resultCode, data)
        mLauncherCallbacks?.onActivityResult(requestCode, resultCode, data)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: kotlin.IntArray
    ) {
        val pendingArgs = mPendingRequestArgs
        if (requestCode == REQUEST_PERMISSION_CALL_PHONE && pendingArgs != null &&
            pendingArgs.requestCode == REQUEST_PERMISSION_CALL_PHONE) {
            setWaitingForResult(null)

            var v: View? = null
            val layout = getCellLayout(pendingArgs.container, pendingArgs.screenId)
            if (layout != null) {
                v = layout.getChildAt(pendingArgs.cellX, pendingArgs.cellY)
            }
            val intent = pendingArgs.pendingIntent!!

            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startActivitySafely(v, intent, null, null)
            } else {
                // TODO: Show a snack bar with link to settings
                Toast.makeText(this, getString(R.string.msg_no_phone_permission,
                    getString(R.string.derived_app_name)), Toast.LENGTH_SHORT).show()
            }
        }
        @Suppress("UNCHECKED_CAST")
        mLauncherCallbacks?.onRequestPermissionsResult(requestCode,
            permissions as Array<String>, grantResults)
    }

    /**
     * Check to see if a given screen id exists. If not, create it at the end, return the new id.
     *
     * @param screenId the screen id to check
     * @return the new screen, or screenId if it exists
     */
    private fun ensurePendingDropLayoutExists(screenId: Int): Int {
        val dropLayout: CellLayout? = mWorkspace.getScreenWithId(screenId)
        return if (dropLayout == null) {
            // it's possible that the add screen was removed because it was
            // empty and a re-bind occurred
            mWorkspace.addExtraEmptyScreen()
            mWorkspace.commitExtraEmptyScreen()
        } else {
            screenId
        }
    }

    fun completeTwoStageWidgetDrop(
        resultCode: Int, appWidgetId: Int, requestArgs: PendingRequestArgs
    ) {
        val cellLayout = mWorkspace.getScreenWithId(requestArgs.screenId)
        var onCompleteRunnable: Runnable? = null
        var animationType = 0

        var boundWidget: AppWidgetHostView? = null
        if (resultCode == RESULT_OK) {
            animationType = Workspace.COMPLETE_TWO_STAGE_WIDGET_DROP_ANIMATION
            val layout = mAppWidgetHost.createView(this, appWidgetId,
                requestArgs.widgetHandler!!.getProviderInfo(this))
            boundWidget = layout
            onCompleteRunnable = Runnable {
                completeAddAppWidget(appWidgetId, requestArgs, layout, null)
                mStateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())
            }
        } else if (resultCode == RESULT_CANCELED) {
            mAppWidgetHost.deleteAppWidgetId(appWidgetId)
            animationType = Workspace.CANCEL_TWO_STAGE_WIDGET_DROP_ANIMATION
        }
        if (mDragLayer.animatedView != null) {
            mWorkspace.animateWidgetDrop(requestArgs, cellLayout!!,
                mDragLayer.animatedView as DragView, onCompleteRunnable,
                animationType, boundWidget, true)
        } else onCompleteRunnable?.run()
    }

    override fun onStop() {
        super.onStop()

        mLauncherCallbacks?.onStop()

        mAppWidgetHost.setListenIfResumed(false)

        NotificationListener.removeNotificationsChangedListener()
        stateManager.moveToRestState()

        UiFactory.onLauncherStateOrResumeChanged(this)

        // Workaround for b/78520668, explicitly trim memory once UI is hidden
        onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
    }

    override fun onStart() {
        RaceConditionTracker.onEvent(ON_START_EVT, ENTER)
        super.onStart()
        mLauncherCallbacks?.onStart()
        mAppWidgetHost.setListenIfResumed(true)
        RaceConditionTracker.onEvent(ON_START_EVT, EXIT)
    }

    private fun handleDeferredResume() {
        if (hasBeenResumed() && !mStateManager.state.disableInteraction) {

            UiFactory.onLauncherStateOrResumeChanged(this)
            AppLaunchTracker.INSTANCE.get(this).onReturnedToHome()

            // Process any items that were added while Launcher was away.
            InstallShortcutReceiver.disableAndFlushInstallQueue(
                InstallShortcutReceiver.FLAG_ACTIVITY_PAUSED, this)

            // Refresh shortcuts if the permission changed.
            mModel.refreshShortcutsIfRequired()

            // Set the notification listener and fetch updated notifications when we resume
            NotificationListener.setNotificationsChangedListener(
                NotificationListenerProxy.INSTANCE)

            DiscoveryBounce.showForHomeIfNeeded(this)

            if (mPendingActivityRequestCode != -1 && isInState(NORMAL)) {
                UiFactory.resetPendingActivityResults(this, mPendingActivityRequestCode)
            }
            mDeferredResumePending = false
        } else {
            mDeferredResumePending = true
        }
    }

    open fun onStateSetStart(state: LauncherState) {
        if (mDeferredResumePending) {
            handleDeferredResume()
        }
        mLauncherCallbacks?.onStateChanged()
    }

    open fun onStateSetEnd(state: LauncherState) {
        appWidgetHost.setResumed(state === LauncherState.NORMAL)
        workspace.clipChildren = !state.disablePageClipping
        finishAutoCancelActionMode()
    }

    override fun onResume() {
        RaceConditionTracker.onEvent(ON_RESUME_EVT, ENTER)
        TraceHelper.beginSection("ON_RESUME")
        super.onResume()
        TraceHelper.partitionSection("ON_RESUME", "superCall")

        mHandler.removeCallbacks(mHandleDeferredResume)
        Utilities.postAsyncCallback(mHandler, mHandleDeferredResume)

        if (mOnResumeCallbacks.isNotEmpty()) {
            val resumeCallbacks = ArrayList(mOnResumeCallbacks)
            mOnResumeCallbacks.clear()
            for (i in resumeCallbacks.indices.reversed()) {
                resumeCallbacks[i].onLauncherResume()
            }
            resumeCallbacks.clear()
        }

        mLauncherCallbacks?.onResume()

        TraceHelper.endSection("ON_RESUME")
        RaceConditionTracker.onEvent(ON_RESUME_EVT, EXIT)
    }

    override fun onPause() {
        // Ensure that items added to Launcher are queued until Launcher returns
        InstallShortcutReceiver.enableInstallQueue(InstallShortcutReceiver.FLAG_ACTIVITY_PAUSED)

        super.onPause()
        mDragController.cancelDrag()
        mDragController.resetLastGestureUpTime()
        mDropTargetBar.animateToVisibility(false)
        mLauncherCallbacks?.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        UiFactory.onLauncherStateOrResumeChanged(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        mStateManager.onWindowFocusChanged()
    }

    interface LauncherOverlay {
        /**
         * Touch interaction leading to overscroll has begun
         */
        fun onScrollInteractionBegin()

        /**
         * Touch interaction related to overscroll has ended
         */
        fun onScrollInteractionEnd()

        /**
         * Scroll progress, between 0 and 100, when the user scrolls beyond the leftmost
         * screen (or in the case of RTL, the rightmost screen).
         */
        fun onScrollChange(progress: Float, rtl: Boolean)

        /**
         * Called when the launcher is ready to use the overlay
         * @param callbacks A set of callbacks provided by Launcher in relation to the overlay
         */
        fun setOverlayCallbacks(callbacks: LauncherOverlayCallbacks)
    }

    fun interface LauncherOverlayCallbacks {
        fun onScrollChanged(progress: Float)
    }

    internal inner class LauncherOverlayCallbacksImpl : LauncherOverlayCallbacks {
        override fun onScrollChanged(progress: Float) {
            if (::mWorkspace.isInitialized) {
                mWorkspace.onOverlayScrollChanged(progress)
            }
        }
    }

    fun isInState(state: LauncherState): Boolean = mStateManager.state === state

    /**
     * Restores the previous state, if it exists.
     *
     * @param savedState The previous state.
     */
    private fun restoreState(savedState: Bundle?) {
        if (savedState == null) {
            return
        }

        val stateOrdinal = savedState.getInt(RUNTIME_STATE, NORMAL.ordinal)
        val stateValues = LauncherState.values()
        val state = stateValues[stateOrdinal]
        if (!state.disableRestore) {
            mStateManager.goToState(state, false /* animated */)
        }

        val requestArgs = savedState.getParcelable(
            RUNTIME_STATE_PENDING_REQUEST_ARGS, PendingRequestArgs::class.java)
        if (requestArgs != null) {
            setWaitingForResult(requestArgs)
        }
        mPendingActivityRequestCode = savedState.getInt(RUNTIME_STATE_PENDING_REQUEST_CODE)

        mPendingActivityResult = savedState.getParcelable(
            RUNTIME_STATE_PENDING_ACTIVITY_RESULT, ActivityResultInfo::class.java)

        val widgetsState = savedState.getSparseParcelableArray(
            RUNTIME_STATE_WIDGET_PANEL, Parcelable::class.java)
        if (widgetsState != null) {
            WidgetsFullSheet.show(this, false).restoreHierarchyState(widgetsState)
        }
    }

    /**
     * Finds all the views we need and configure them properly.
     */
    private fun setupViews() {
        mDragLayer = findViewById(R.id.drag_layer)
        mFocusHandler = mDragLayer.focusIndicatorHelper
        mWorkspace = mDragLayer.findViewById(R.id.workspace)
        mWorkspace.initParentViews(mDragLayer)
        mOverviewPanel = findViewById(R.id.overview_panel)
        mHotseat = findViewById(R.id.hotseat)

        // Edge-to-edge (drawing behind the system bars) is enforced since targetSdk 35.

        // Setup the drag layer
        mDragLayer.setup(mDragController, mWorkspace)
        mCancelTouchController = UiFactory.enableLiveUIChanges(this)

        mWorkspace.setup(mDragController)
        // Until the workspace is bound, ensure that we keep the wallpaper offset locked to the
        // default state, otherwise we will update to the wrong offsets in RTL
        mWorkspace.lockWallpaperToDefaultPage()
        mWorkspace.bindAndInitFirstWorkspaceScreen(null /* recycled qsb */)
        mDragController.addDragListener(mWorkspace)

        // Get the search/delete/uninstall bar
        mDropTargetBar = mDragLayer.findViewById(R.id.drop_target_bar)

        // Setup Apps
        mAppsView = findViewById(R.id.apps_view)

        // Setup Scrim
        mScrimView = findViewById(R.id.scrim_view)

        // Setup the drag controller (drop targets have to be added in reverse order in priority)
        mDragController.setMoveTarget(mWorkspace)
        mDropTargetBar.setup(mDragController)

        mAllAppsController.setupViews(mAppsView)
    }

    /**
     * Creates a view representing a shortcut.
     *
     * @param info The data structure describing the shortcut.
     */
    fun createShortcut(info: WorkspaceItemInfo): View =
        createShortcut(mWorkspace.getChildAt(mWorkspace.currentPage) as ViewGroup, info)

    /**
     * Creates a view representing a shortcut inflated from the specified resource.
     *
     * @param parent The group the shortcut belongs to.
     * @param info   The data structure describing the shortcut.
     * @return A View inflated from layoutResId.
     */
    fun createShortcut(parent: ViewGroup, info: WorkspaceItemInfo): View {
        val favorite = LayoutInflater.from(parent.context)
            .inflate(R.layout.app_icon, parent, false) as BubbleTextView
        favorite.applyFromWorkspaceItem(info)
        favorite.setOnClickListener(ItemClickHandler.INSTANCE)
        favorite.onFocusChangeListener = mFocusHandler
        return favorite
    }

    /**
     * Add a shortcut to the workspace or to a Folder.
     *
     * @param data The intent describing the shortcut.
     */
    private fun completeAddShortcut(
        data: Intent?, container: Int, screenId: Int, cellX: Int,
        cellY: Int, args: PendingRequestArgs
    ) {
        if (args.requestCode != REQUEST_CREATE_SHORTCUT ||
            args.pendingIntent!!.component == null) {
            return
        }

        val cellXY = mTmpAddItemCellCoordinates
        val layout = getCellLayout(container, screenId)

        var info = LauncherAppsCompatVO.createWorkspaceItemFromPinItemRequest(
            this, LauncherAppsCompatVO.getPinItemRequest(data!!), 0)

        if (info == null) {
            // Legacy shortcuts are only supported for primary profile.
            info = if (Process.myUserHandle() == args.user)
                InstallShortcutReceiver.fromShortcutIntent(this, data) else null

            if (info == null) {
                Log.e(TAG, "Unable to parse a valid custom shortcut result")
                return
            } else if (!PackageManagerHelper(this).hasPermissionForActivity(
                    info.intent!!, args.pendingIntent!!.component!!.packageName)) {
                // The app is trying to add a shortcut without sufficient permissions
                Log.e(TAG, "Ignoring malicious intent " + info.intent!!.toUri(0))
                return
            }
        }

        if (container < 0) {
            // Adding a shortcut to the Workspace.
            val view = createShortcut(info)
            var foundCellSpan: Boolean
            // First we check if we already know the exact location where we want to add this item.
            if (cellX >= 0 && cellY >= 0) {
                cellXY[0] = cellX
                cellXY[1] = cellY
                foundCellSpan = true

                // If appropriate, either create a folder or add to an existing folder
                if (mWorkspace.createUserFolderIfNecessary(view, container, layout!!, cellXY, 0f,
                        true, null)) {
                    return
                }
                val dragObject = DragObject()
                dragObject.dragInfo = info
                if (mWorkspace.addToExistingFolderIfNecessary(view, layout!!, cellXY, 0f, dragObject,
                        true)) {
                    return
                }
            } else {
                foundCellSpan = layout!!.findCellForSpan(cellXY, 1, 1)
            }

            if (!foundCellSpan) {
                mWorkspace.onNoCellFound(layout)
                return
            }

            modelWriter.addItemToDatabase(info, container, screenId, cellXY[0], cellXY[1])
            mWorkspace.addInScreen(view, info)
        } else {
            // Adding a shortcut to a Folder.
            val folderIcon = findFolderIcon(container)
            if (folderIcon != null) {
                val folderInfo = folderIcon.tag as FolderInfo
                folderInfo.add(info, args.rank, false)
            } else {
                Log.e(TAG, "Could not find folder with id $container to add shortcut.")
            }
        }
    }

    fun findFolderIcon(folderIconId: Int): FolderIcon? =
        mWorkspace.getHomescreenIconByItemId(folderIconId) as FolderIcon?

    /**
     * Add a widget to the workspace.
     *
     * @param appWidgetId The app widget id
     */
    fun completeAddAppWidget(
        appWidgetId: Int, itemInfo: ItemInfo,
        hostView: AppWidgetHostView?, appWidgetInfo: LauncherAppWidgetProviderInfo?
    ) {
        val providerInfo = appWidgetInfo
            ?: mAppWidgetManager.getLauncherAppWidgetInfo(appWidgetId)!!

        val launcherInfo = LauncherAppWidgetInfo(appWidgetId, providerInfo.provider)
        launcherInfo.spanX = itemInfo.spanX
        launcherInfo.spanY = itemInfo.spanY
        launcherInfo.minSpanX = itemInfo.minSpanX
        launcherInfo.minSpanY = itemInfo.minSpanY
        launcherInfo.user = providerInfo.profile

        modelWriter.addItemToDatabase(launcherInfo,
            itemInfo.container, itemInfo.screenId, itemInfo.cellX, itemInfo.cellY)

        // Perform actual inflation because we're live
        val view = hostView ?: mAppWidgetHost.createView(this, appWidgetId, providerInfo)
        view.visibility = View.VISIBLE
        prepareAppWidget(view, launcherInfo)
        mWorkspace.addInScreen(view, launcherInfo)
    }

    private fun prepareAppWidget(hostView: AppWidgetHostView, item: LauncherAppWidgetInfo) {
        hostView.tag = item
        item.onBindAppWidget(this, hostView)
        hostView.isFocusable = true
        hostView.onFocusChangeListener = mFocusHandler
    }

    private val mScreenOffReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Reset AllApps to its initial state only if we are not in the middle of
            // processing a multi-step drop
            if (mPendingRequestArgs == null) {
                mStateManager.goToState(NORMAL)
            }
        }
    }

    fun updateNotificationDots(updatedDots: Predicate<PackageUserKey>) {
        mWorkspace.updateNotificationDots(updatedDots)
        mAppsView.appsStore.updateNotificationDots(updatedDots)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncherCallbacks?.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncherCallbacks?.onDetachedFromWindow()
    }

    val allAppsController: AllAppsTransitionController
        get() = mAllAppsController

    override val rootView: LauncherRootView
        get() = mLauncherView as LauncherRootView

    override val dragLayer: DragLayer
        get() = mDragLayer

    override val dragLayerOrNull: DragLayer?
        get() = if (::mDragLayer.isInitialized) mDragLayer else null

    val isWorkspaceReady: Boolean
        get() = ::mWorkspace.isInitialized

    val appsView: AllAppsContainerView
        get() = mAppsView

    val workspace: Workspace
        get() = mWorkspace

    val hotseat: Hotseat
        get() = mHotseat!!

    @Suppress("UNCHECKED_CAST")
    override fun <T : View?> getOverviewPanel(): T = mOverviewPanel as T

    val dropTargetBar: DropTargetBar
        get() = mDropTargetBar

    val appWidgetHost: LauncherAppWidgetHost
        get() = mAppWidgetHost

    val model: LauncherModel
        get() = mModel

    val modelWriter: ModelWriter
        get() = mModelWriter

    override val sharedPrefs: SharedPreferences
        get() = mSharedPrefs

    val orientation: Int
        get() = mOldConfig.orientation

    override fun onNewIntent(intent: Intent) {
        TraceHelper.beginSection("NEW_INTENT")
        super.onNewIntent(intent)

        val alreadyOnHome = hasWindowFocus() &&
                ((intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) !=
                        Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT)

        // Check this condition before handling isActionMain, as this will get reset.
        val shouldMoveToDefaultScreen = alreadyOnHome && isInState(NORMAL) &&
                AbstractFloatingView.getTopOpenView(this) == null
        val isActionMain = Intent.ACTION_MAIN == intent.action
        val internalStateHandled = InternalStateHandler.handleNewIntent(this, intent, isStarted)

        if (isActionMain) {
            if (!internalStateHandled) {
                // In all these cases, only animate if we're already on home
                AbstractFloatingView.closeAllOpenViews(this, isStarted)

                if (!isInState(NORMAL)) {
                    // Only change state, if not already the same. This prevents cancelling any
                    // animations running as part of resume
                    mStateManager.goToState(NORMAL)
                }

                // Reset the apps view
                if (!alreadyOnHome) {
                    mAppsView.reset(isStarted /* animate */)
                }

                if (shouldMoveToDefaultScreen && !mWorkspace.isHandlingTouch) {
                    // Shade: Home on the home screen opens the app drawer (no search keyboard),
                    // just as Home in the app drawer returns to the home screen.
                    mStateManager.goToState(ALL_APPS, true /* animated */)
                }
            }

            val v = window.peekDecorView()
            if (v != null && v.windowToken != null) {
                UiThreadHelper.hideKeyboardSync(this, v.windowToken)
            }

            mLauncherCallbacks?.onHomeIntent(internalStateHandled)
        }
        TraceHelper.endSection("NEW_INTENT")
    }

    override fun onRestoreInstanceState(state: Bundle) {
        super.onRestoreInstanceState(state)
        mWorkspace.restoreInstanceStateForChild(mSynchronouslyBoundPage)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (mWorkspace.childCount > 0) {
            outState.putInt(RUNTIME_STATE_CURRENT_SCREEN, mWorkspace.nextPage)
        }
        outState.putInt(RUNTIME_STATE, mStateManager.state.ordinal)

        val widgets: AbstractFloatingView? = AbstractFloatingView
            .getOpenView(this, AbstractFloatingView.TYPE_WIDGETS_FULL_SHEET)
        if (widgets != null) {
            val widgetsState = SparseArray<Parcelable>()
            widgets.saveHierarchyState(widgetsState)
            outState.putSparseParcelableArray(RUNTIME_STATE_WIDGET_PANEL, widgetsState)
        } else {
            outState.remove(RUNTIME_STATE_WIDGET_PANEL)
        }

        // We close any open folders and shortcut containers that are not safe for rebind,
        // and we need to make sure this state is reflected.
        AbstractFloatingView.closeOpenViews(this, false, TYPE_ALL and TYPE_REBIND_SAFE.inv())
        finishAutoCancelActionMode()

        if (mPendingRequestArgs != null) {
            outState.putParcelable(RUNTIME_STATE_PENDING_REQUEST_ARGS, mPendingRequestArgs)
        }
        outState.putInt(RUNTIME_STATE_PENDING_REQUEST_CODE, mPendingActivityRequestCode)

        if (mPendingActivityResult != null) {
            outState.putParcelable(RUNTIME_STATE_PENDING_ACTIVITY_RESULT, mPendingActivityResult)
        }

        super.onSaveInstanceState(outState)

        mLauncherCallbacks?.onSaveInstanceState(outState)
    }

    public override fun onDestroy() {
        super.onDestroy()

        unregisterReceiver(mScreenOffReceiver)
        mWorkspace.removeFolderListeners()

        mCancelTouchController?.run()
        mCancelTouchController = null

        // Stop callbacks from LauncherModel
        // It's possible to receive onDestroy after a new Launcher activity has
        // been created. In this case, don't interfere with the new Launcher.
        if (mModel.isCurrentCallbacks(this)) {
            mModel.stopLoader()
            LauncherAppState.getInstance(this).setLauncher(null)
        }
        mRotationHelper.destroy()

        try {
            mAppWidgetHost.stopListening()
        } catch (ex: NullPointerException) {
            Log.w(TAG, "problem while stopping AppWidgetHost during Launcher destruction", ex)
        }

        TextKeyListener.getInstance().release()
        clearPendingBinds()
        LauncherAppState.getIDP(this).removeOnChangeListener(this)
        mLauncherCallbacks?.onDestroy()
    }

    override val accessibilityDelegate: LauncherAccessibilityDelegate
        get() = mAccessibilityDelegate

    val dragController: DragController
        get() = mDragController

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode != -1) {
            mPendingActivityRequestCode = requestCode
        }
        if (requestCode == -1 ||
            !UiFactory.startActivityForResult(this, intent, requestCode, options)) {
            super.startActivityForResult(intent, requestCode, options)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun startIntentSenderForResult(
        intent: IntentSender, requestCode: Int,
        fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?
    ) {
        if (requestCode != -1) {
            mPendingActivityRequestCode = requestCode
        }
        if (requestCode == -1 || !UiFactory.startIntentSenderForResult(this, intent, requestCode,
                fillInIntent, flagsMask, flagsValues, extraFlags, options)) {
            try {
                super.startIntentSenderForResult(intent, requestCode,
                    fillInIntent, flagsMask, flagsValues, extraFlags, options)
            } catch (e: IntentSender.SendIntentException) {
                throw ActivityNotFoundException()
            }
        }
    }

    /**
     * Indicates that we want global search for this activity by setting the globalSearch
     * argument for [startSearch] to true.
     */
    override fun startSearch(
        initialQuery: String?, selectInitialQuery: Boolean,
        appSearchData: Bundle?, globalSearch: Boolean
    ) {
        var searchData = appSearchData
        if (searchData == null) {
            searchData = Bundle()
            searchData.putString("source", "launcher-search")
        }

        val callbacks = mLauncherCallbacks
        if (callbacks == null ||
            !callbacks.startSearch(initialQuery, selectInitialQuery, searchData)) {
            // Starting search from the callbacks failed. Start the default global search.
            super.startSearch(initialQuery, selectInitialQuery, searchData, true)
        }

        // We need to show the workspace after starting the search
        mStateManager.goToState(NORMAL)
    }

    val isWorkspaceLocked: Boolean
        get() = mWorkspaceLoading || mPendingRequestArgs != null

    val isWorkspaceLoading: Boolean
        get() = mWorkspaceLoading

    private fun setWorkspaceLoading(value: Boolean) {
        mWorkspaceLoading = value
    }

    fun setWaitingForResult(args: PendingRequestArgs?) {
        mPendingRequestArgs = args
    }

    fun addAppWidgetFromDropImpl(
        appWidgetId: Int, info: ItemInfo, boundWidget: AppWidgetHostView?,
        addFlowHandler: WidgetAddFlowHandler
    ) {
        if (LOGD) {
            Log.d(TAG, "Adding widget from drop")
        }
        addAppWidgetImpl(appWidgetId, info, boundWidget, addFlowHandler, 0)
    }

    fun addAppWidgetImpl(
        appWidgetId: Int, info: ItemInfo,
        boundWidget: AppWidgetHostView?, addFlowHandler: WidgetAddFlowHandler, delay: Int
    ) {
        if (!addFlowHandler.startConfigActivity(this, appWidgetId, info,
                REQUEST_CREATE_APPWIDGET)) {
            // If the configuration flow was not started, add the widget

            val onComplete = Runnable {
                // Exit spring loaded mode if necessary after adding the widget
                mStateManager.goToState(NORMAL, SPRING_LOADED_EXIT_DELAY.toLong())
            }
            completeAddAppWidget(appWidgetId, info, boundWidget,
                addFlowHandler.getProviderInfo(this))
            mWorkspace.removeExtraEmptyScreenDelayed(true, onComplete, delay, false)
        }
    }

    fun addPendingItem(
        info: PendingAddItemInfo, container: Int, screenId: Int,
        cell: kotlin.IntArray?, spanX: Int, spanY: Int
    ) {
        info.container = container
        info.screenId = screenId
        if (cell != null) {
            info.cellX = cell[0]
            info.cellY = cell[1]
        }
        info.spanX = spanX
        info.spanY = spanY

        when (info.itemType) {
            LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET,
            LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET ->
                addAppWidgetFromDrop(info as PendingAddWidgetInfo)
            LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT ->
                processShortcutFromDrop(info as PendingAddShortcutInfo)
            else -> throw IllegalStateException("Unknown item type: " + info.itemType)
        }
    }

    /**
     * Process a shortcut drop.
     */
    private fun processShortcutFromDrop(info: PendingAddShortcutInfo) {
        val intent = Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(info.componentName)
        setWaitingForResult(PendingRequestArgs.forIntent(REQUEST_CREATE_SHORTCUT, intent, info))
        if (!info.activityInfo.startConfigActivity(this, REQUEST_CREATE_SHORTCUT)) {
            handleActivityResult(REQUEST_CREATE_SHORTCUT, RESULT_CANCELED, null)
        }
    }

    /**
     * Process a widget drop.
     */
    private fun addAppWidgetFromDrop(info: PendingAddWidgetInfo) {
        val hostView = info.boundWidget
        val appWidgetId: Int
        val addFlowHandler = info.getHandler()
        if (hostView != null) {
            // In the case where we've prebound the widget, we remove it from the DragLayer
            if (LOGD) {
                Log.d(TAG, "Removing widget view from drag layer and setting boundWidget to null")
            }
            dragLayer.removeView(hostView)

            appWidgetId = hostView.appWidgetId
            addAppWidgetFromDropImpl(appWidgetId, info, hostView, addFlowHandler)

            // Clear the boundWidget so that it doesn't get destroyed.
            info.boundWidget = null
        } else {
            // In this case, we either need to start an activity to get permission to bind
            // the widget, or we need to start an activity to configure the widget, or both.
            appWidgetId = appWidgetHost.allocateAppWidgetId()
            val options = info.bindOptions

            val success = mAppWidgetManager.bindAppWidgetIdIfAllowed(
                appWidgetId, info.info!!, options)
            if (success) {
                addAppWidgetFromDropImpl(appWidgetId, info, null, addFlowHandler)
            } else {
                addFlowHandler.startBindFlow(this, appWidgetId, info, REQUEST_BIND_APPWIDGET)
            }
        }
    }

    fun addFolder(
        layout: CellLayout, container: Int, screenId: Int, cellX: Int, cellY: Int
    ): FolderIcon {
        val folderInfo = FolderInfo()
        folderInfo.title = ""

        // Update the model
        modelWriter.addItemToDatabase(folderInfo, container, screenId, cellX, cellY)

        // Create the view
        val newFolder = FolderIcon.fromXml(R.layout.folder_icon, this, layout, folderInfo)
        mWorkspace.addInScreen(newFolder, folderInfo)
        // Force measure the new folder icon
        val parent = mWorkspace.getParentCellLayoutForView(newFolder)
        parent!!.shortcutsAndWidgets.measureChild(newFolder)
        return newFolder
    }

    /**
     * Unbinds the view for the specified item, and removes the item and all its children.
     *
     * @param v the view being removed.
     * @param itemInfo the [ItemInfo] for this view.
     * @param deleteFromDb whether or not to delete this item from the db.
     */
    fun removeItem(v: View?, itemInfo: ItemInfo, deleteFromDb: Boolean): Boolean {
        if (itemInfo is WorkspaceItemInfo) {
            // Remove the shortcut from the folder before removing it from launcher
            val folderIcon = mWorkspace.getHomescreenIconByItemId(itemInfo.container)
            if (folderIcon is FolderIcon) {
                (folderIcon.tag as FolderInfo).remove(itemInfo, true)
            } else {
                mWorkspace.removeWorkspaceItem(v)
            }
            if (deleteFromDb) {
                modelWriter.deleteItemFromDatabase(itemInfo)
            }
        } else if (itemInfo is FolderInfo) {
            if (v is FolderIcon) {
                v.removeListeners()
            }
            mWorkspace.removeWorkspaceItem(v)
            if (deleteFromDb) {
                modelWriter.deleteFolderAndContentsFromDatabase(itemInfo)
            }
        } else if (itemInfo is LauncherAppWidgetInfo) {
            mWorkspace.removeWorkspaceItem(v)
            if (deleteFromDb) {
                modelWriter.deleteWidgetInfo(itemInfo, appWidgetHost)
            }
        } else {
            return false
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        event.keyCode == KeyEvent.KEYCODE_HOME || super.dispatchKeyEvent(event)

    /**
     * Handles the system back gesture/button. Registered as OnBackInvokedCallback in onCreate
     * (predictive back is enabled in the manifest, so onBackPressed is no longer called).
     */
    protected open fun onBackInvoked() {
        if (finishAutoCancelActionMode()) {
            return
        }
        if (mLauncherCallbacks?.handleBackPressed() == true) {
            return
        }

        if (mDragController.isDragging) {
            mDragController.cancelDrag()
            return
        }

        val topView = AbstractFloatingView.getTopOpenView(this)
        if (topView != null && topView.onBackPressed()) {
            // Handled by the floating view.
        } else {
            mStateManager.state.onBackPressed(this)
        }
    }

    @TargetApi(Build.VERSION_CODES.M)
    override fun getActivityLaunchOptions(v: View): ActivityOptions? =
        mAppTransitionManager.getActivityLaunchOptions(this, v)

    val appTransitionManager: LauncherAppTransitionManager
        get() = mAppTransitionManager

    @TargetApi(Build.VERSION_CODES.M)
    override fun onErrorStartingShortcut(intent: Intent, info: ItemInfo): Boolean {
        // Due to legacy reasons, direct call shortcuts require Launchers to have the
        // corresponding permission. Show the appropriate permission prompt if that
        // is the case.
        return if (intent.component == null &&
            Intent.ACTION_CALL == intent.action &&
            checkSelfPermission(android.Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED) {

            setWaitingForResult(PendingRequestArgs
                .forIntent(REQUEST_PERMISSION_CALL_PHONE, intent, info))
            requestPermissions(arrayOf(android.Manifest.permission.CALL_PHONE),
                REQUEST_PERMISSION_CALL_PHONE)
            true
        } else {
            false
        }
    }

    override fun startActivitySafely(
        v: View?, intent: Intent, item: ItemInfo?, sourceContainer: String?
    ): Boolean {
        if (!hasBeenResumed()) {
            // Workaround an issue where the WM launch animation is clobbered when finishing the
            // recents animation into launcher. Defer launching the activity until Launcher is
            // next resumed.
            addOnResumeCallback { startActivitySafely(v, intent, item, sourceContainer) }
            UiFactory.clearSwipeSharedState(true /* finishAnimation */)
            return true
        }

        val success = super.startActivitySafely(v, intent, item, sourceContainer)
        if (success && v is BubbleTextView) {
            // This is set to the view that launched the activity that navigated the user away
            // from launcher. Since there is no callback for when the activity has finished
            // launching, enable the press state and keep this reference to reset the press
            // state when we return to launcher.
            v.setStayPressed(true)
            addOnResumeCallback(v)
        }
        return success
    }

    fun isHotseatLayout(layout: View?): Boolean {
        // TODO: Remove this method
        return mHotseat != null && layout === mHotseat
    }

    /**
     * Returns the CellLayout of the specified container at the specified screen.
     */
    fun getCellLayout(container: Int, screenId: Int): CellLayout? =
        if (container == LauncherSettings.Favorites.CONTAINER_HOTSEAT)
            mHotseat else mWorkspace.getScreenWithId(screenId)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            // The widget preview db can result in holding onto over
            // 3MB of memory for caching which isn't necessary.
            SQLiteDatabase.releaseMemory()

            // This clears all widget bitmaps from the widget tray
            // TODO(hyunyoungs)
        }
        mLauncherCallbacks?.onTrimMemory(level)
        UiFactory.onTrimMemory(this, level)
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        val result = super.dispatchPopulateAccessibilityEvent(event)
        val text = event.text
        text.clear()
        // Populate event with a fake title based on the current state.
        // TODO: When can workspace be null?
        text.add(if (!::mWorkspace.isInitialized)
            getString(R.string.all_apps_home_button_label)
        else mStateManager.state.getDescription(this))
        return result
    }

    fun addOnResumeCallback(callback: OnResumeCallback) {
        mOnResumeCallbacks.add(callback)
    }

    /**
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override val currentWorkspaceScreen: Int
        get() = if (::mWorkspace.isInitialized) mWorkspace.currentPage else 0

    /**
     * Clear any pending bind callbacks. This is called when is loader is planning to
     * perform a full rebind from scratch.
     */
    override fun clearPendingBinds() {
        val executor = mPendingExecutor
        if (executor != null) {
            executor.markCompleted()
            mPendingExecutor = null

            // We might have set this flag previously and forgot to clear it.
            mAppsView.appsStore
                .disableDeferUpdatesSilently(AllAppsStore.DEFER_UPDATES_NEXT_DRAW)
        }
    }

    /**
     * Refreshes the shortcuts shown on the workspace.
     *
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override fun startBinding() {
        TraceHelper.beginSection("startBinding")
        // Floating panels (except the full widget sheet) are associated with individual icons. If
        // we are starting a fresh bind, close all such panels as all the icons are about
        // to go away.
        AbstractFloatingView.closeOpenViews(this, true, TYPE_ALL and TYPE_REBIND_SAFE.inv())

        setWorkspaceLoading(true)

        // Clear the workspace because it's going to be rebound
        mDragController.cancelDrag()

        mWorkspace.clearDropTargets()
        mWorkspace.removeAllWorkspaceScreens()
        mAppWidgetHost.clearViews()

        mHotseat?.resetLayout(wallpaperDeviceProfile.isVerticalBarLayout)
        TraceHelper.endSection("startBinding")
    }

    override fun bindScreens(orderedScreenIds: IntArray) {
        // Make sure the first screen is always at the start.
        if (FeatureFlags.QSB_ON_FIRST_SCREEN &&
            orderedScreenIds.indexOf(Workspace.FIRST_SCREEN_ID) != 0) {
            orderedScreenIds.removeValue(Workspace.FIRST_SCREEN_ID)
            orderedScreenIds.add(0, Workspace.FIRST_SCREEN_ID)
        } else if (!FeatureFlags.QSB_ON_FIRST_SCREEN && orderedScreenIds.isEmpty()) {
            // If there are no screens, we need to have an empty screen
            mWorkspace.addExtraEmptyScreen()
        }
        bindAddScreens(orderedScreenIds)

        // After we have added all the screens, if the wallpaper was locked to the default state,
        // then notify to indicate that it can be released and a proper wallpaper offset can be
        // computed before the next layout
        mWorkspace.unlockWallpaperFromDefaultPageOnNextLayout()
    }

    private fun bindAddScreens(orderedScreenIds: IntArray) {
        val count = orderedScreenIds.size()
        for (i in 0 until count) {
            val screenId = orderedScreenIds[i]
            if (!FeatureFlags.QSB_ON_FIRST_SCREEN || screenId != Workspace.FIRST_SCREEN_ID) {
                // No need to bind the first screen, as its always bound.
                mWorkspace.insertNewWorkspaceScreenBeforeEmptyScreen(screenId)
            }
        }
    }

    override fun preAddApps() {
        // If there's an undo snackbar, force it to complete to ensure empty screens are removed
        // before trying to add new items.
        mModelWriter.commitDelete()
        val snackbar: AbstractFloatingView? = AbstractFloatingView.getOpenView(this, TYPE_SNACKBAR)
        snackbar?.post { snackbar.close(true) }
    }

    override fun bindAppsAdded(
        newScreens: IntArray?, addNotAnimated: ArrayList<ItemInfo>?,
        addAnimated: ArrayList<ItemInfo>?
    ) {
        // Add the new screens
        if (newScreens != null) {
            bindAddScreens(newScreens)
        }

        // We add the items without animation on non-visible pages, and with
        // animations on the new page (which we will try and snap to).
        if (!addNotAnimated.isNullOrEmpty()) {
            bindItems(addNotAnimated, false)
        }
        if (!addAnimated.isNullOrEmpty()) {
            bindItems(addAnimated, true)
        }

        // Remove the extra empty screen
        mWorkspace.removeExtraEmptyScreen(false, false)
    }

    /**
     * Bind the items start-end from the list.
     *
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override fun bindItems(shortcuts: MutableList<ItemInfo>, forceAnimateIcons: Boolean) {
        val items = shortcuts
        // Get the list of added items and intersect them with the set of items here
        val bounceAnims: MutableCollection<Animator> = ArrayList()
        val animateIcons = forceAnimateIcons && canRunNewAppsAnimation()
        val workspace = mWorkspace
        var newItemsScreenId = -1
        val end = items.size
        for (i in 0 until end) {
            val item = items[i]

            // Short circuit if we are loading dock items for a configuration which has no dock
            if (item.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT &&
                mHotseat == null) {
                continue
            }

            val view: View = when (item.itemType) {
                LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT,
                LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT -> {
                    val info = item as WorkspaceItemInfo
                    createShortcut(info)
                }
                LauncherSettings.Favorites.ITEM_TYPE_FOLDER -> {
                    FolderIcon.fromXml(R.layout.folder_icon, this,
                        workspace.getChildAt(workspace.currentPage) as ViewGroup,
                        item as FolderInfo)
                }
                LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
                LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> {
                    inflateAppWidget(item as LauncherAppWidgetInfo) ?: continue
                }
                else -> throw RuntimeException("Invalid Item Type")
            }

            /*
             * Remove colliding items.
             */
            if (item.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                val cl: CellLayout? = mWorkspace.getScreenWithId(item.screenId)
                if (cl != null && cl.isOccupied(item.cellX, item.cellY)) {
                    val v = cl.getChildAt(item.cellX, item.cellY)
                    val tag = v?.tag
                    val desc = "Collision while binding workspace item: " + item +
                            ". Collides with " + tag
                    if (BaseFlags.IS_DOGFOOD_BUILD) {
                        throw RuntimeException(desc)
                    } else {
                        Log.d(TAG, desc)
                        modelWriter.deleteItemFromDatabase(item)
                        continue
                    }
                }
            }
            workspace.addInScreenFromBind(view, item)
            if (animateIcons) {
                // Animate all the applications up now
                view.alpha = 0f
                view.scaleX = 0f
                view.scaleY = 0f
                bounceAnims.add(createNewAppBounceAnimation(view, i))
                newItemsScreenId = item.screenId
            }
        }

        // Animate to the correct page
        if (animateIcons && newItemsScreenId > -1) {
            val anim = AnimatorSet()
            anim.playTogether(bounceAnims)

            val currentScreenId = mWorkspace.getScreenIdForPageIndex(mWorkspace.nextPage)
            val newScreenIndex = mWorkspace.getPageIndexForScreenId(newItemsScreenId)
            val startBounceAnimRunnable = Runnable { anim.start() }

            if (newItemsScreenId != currentScreenId) {
                // We post the animation slightly delayed to prevent slowdowns
                // when we are loading right after we return to launcher.
                mWorkspace.postDelayed({
                    if (::mWorkspace.isInitialized) {
                        AbstractFloatingView.closeAllOpenViews(this@Launcher, false)

                        mWorkspace.snapToPage(newScreenIndex)
                        mWorkspace.postDelayed(startBounceAnimRunnable,
                            NEW_APPS_ANIMATION_DELAY.toLong())
                    }
                }, NEW_APPS_PAGE_MOVE_DELAY.toLong())
            } else {
                mWorkspace.postDelayed(startBounceAnimRunnable, NEW_APPS_ANIMATION_DELAY.toLong())
            }
        }
        workspace.requestLayout()
    }

    /**
     * Add the views for a widget to the workspace.
     */
    fun bindAppWidget(item: LauncherAppWidgetInfo) {
        val view = inflateAppWidget(item)
        if (view != null) {
            mWorkspace.addInScreen(view, item)
            mWorkspace.requestLayout()
        }
    }

    private fun inflateAppWidget(item: LauncherAppWidgetInfo): View? {
        if (item.hasOptionFlag(LauncherAppWidgetInfo.OPTION_SEARCH_WIDGET)) {
            item.providerName = QsbContainerView.getSearchComponentName(this)
            if (item.providerName == null) {
                modelWriter.deleteItemFromDatabase(item)
                return null
            }
        }

        if (mIsSafeModeEnabled) {
            val view = PendingAppWidgetHostView(this, item, mIconCache, true)
            prepareAppWidget(view, item)
            return view
        }

        TraceHelper.beginSection("BIND_WIDGET")

        val appWidgetInfo: LauncherAppWidgetProviderInfo? =
            if (item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY)) {
                // If the provider is not ready, bind as a pending widget.
                null
            } else if (item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_ID_NOT_VALID)) {
                // The widget id is not valid. Try to find the widget based on the provider info.
                mAppWidgetManager.findProvider(item.providerName!!, item.user)
            } else {
                mAppWidgetManager.getLauncherAppWidgetInfo(item.appWidgetId)
            }

        // If the provider is ready, but the width is not yet restored, try to restore it.
        if (!item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY) &&
            item.restoreStatus != LauncherAppWidgetInfo.RESTORE_COMPLETED) {
            if (appWidgetInfo == null) {
                Log.d(TAG, "Removing restored widget: id=" + item.appWidgetId +
                        " belongs to component " + item.providerName +
                        ", as the provider is null")
                modelWriter.deleteItemFromDatabase(item)
                return null
            }

            // If we do not have a valid id, try to bind an id.
            if (item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_ID_NOT_VALID)) {
                if (!item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_ID_ALLOCATED)) {
                    // Id has not been allocated yet. Allocate a new id.
                    item.appWidgetId = mAppWidgetHost.allocateAppWidgetId()
                    item.restoreStatus = item.restoreStatus or
                            LauncherAppWidgetInfo.FLAG_ID_ALLOCATED

                    // Also try to bind the widget. If the bind fails, the user will be shown
                    // a click to setup UI, which will ask for the bind permission.
                    val pendingInfo = PendingAddWidgetInfo(appWidgetInfo)
                    pendingInfo.spanX = item.spanX
                    pendingInfo.spanY = item.spanY
                    pendingInfo.minSpanX = item.minSpanX
                    pendingInfo.minSpanY = item.minSpanY
                    var options: Bundle? =
                        WidgetHostViewLoader.getDefaultOptionsForWidget(this, pendingInfo)

                    val isDirectConfig =
                        item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_DIRECT_CONFIG)
                    val bindOptions = item.bindOptions
                    if (isDirectConfig && bindOptions != null) {
                        val newOptions = bindOptions.extras
                        if (options != null) {
                            newOptions!!.putAll(options)
                        }
                        options = newOptions
                    }
                    val success = mAppWidgetManager.bindAppWidgetIdIfAllowed(
                        item.appWidgetId, appWidgetInfo, options)

                    // We tried to bind once. If we were not able to bind, we would need to
                    // go through the permission dialog, which means we cannot skip the config
                    // activity.
                    item.bindOptions = null
                    item.restoreStatus = item.restoreStatus and
                            LauncherAppWidgetInfo.FLAG_DIRECT_CONFIG.inv()

                    // Bind succeeded
                    if (success) {
                        // If the widget has a configure activity, it is still needs to set it
                        // up, otherwise the widget is ready to go.
                        item.restoreStatus = if (appWidgetInfo.configure == null || isDirectConfig)
                            LauncherAppWidgetInfo.RESTORE_COMPLETED
                        else LauncherAppWidgetInfo.FLAG_UI_NOT_READY
                    }

                    modelWriter.updateItemInDatabase(item)
                }
            } else if (item.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_UI_NOT_READY) &&
                appWidgetInfo.configure == null) {
                // The widget was marked as UI not ready, but there is no configure activity to
                // update the UI.
                item.restoreStatus = LauncherAppWidgetInfo.RESTORE_COMPLETED
                modelWriter.updateItemInDatabase(item)
            }
        }

        val view: AppWidgetHostView
        if (item.restoreStatus == LauncherAppWidgetInfo.RESTORE_COMPLETED) {
            // Verify that we own the widget
            if (appWidgetInfo == null) {
                FileLog.e(TAG, "Removing invalid widget: id=" + item.appWidgetId)
                modelWriter.deleteWidgetInfo(item, appWidgetHost)
                return null
            }

            item.minSpanX = appWidgetInfo.minSpanX
            item.minSpanY = appWidgetInfo.minSpanY
            view = mAppWidgetHost.createView(this, item.appWidgetId, appWidgetInfo)
        } else {
            view = PendingAppWidgetHostView(this, item, mIconCache, false)
        }
        prepareAppWidget(view, item)

        TraceHelper.endSection("BIND_WIDGET", "id=" + item.appWidgetId)
        return view
    }

    /**
     * Restores a pending widget.
     *
     * @param appWidgetId The app widget id
     */
    private fun completeRestoreAppWidget(
        appWidgetId: Int, finalRestoreFlag: Int
    ): LauncherAppWidgetInfo? {
        val view: LauncherAppWidgetHostView? = mWorkspace.getWidgetForAppWidgetId(appWidgetId)
        if (view == null || view !is PendingAppWidgetHostView) {
            Log.e(TAG, "Widget update called, when the widget no longer exists.")
            return null
        }

        val info = view.tag as LauncherAppWidgetInfo
        info.restoreStatus = finalRestoreFlag
        if (info.restoreStatus == LauncherAppWidgetInfo.RESTORE_COMPLETED) {
            info.pendingItemInfo = null
        }

        if (view.isReinflateIfNeeded()) {
            view.reInflate()
        }

        modelWriter.updateItemInDatabase(info)
        return info
    }

    override fun onPageBoundSynchronously(page: Int) {
        mSynchronouslyBoundPage = page
    }

    override fun executeOnNextDraw(executor: ViewOnDrawExecutor) {
        clearPendingBinds()
        mPendingExecutor = executor
        if (!isInState(ALL_APPS)) {
            mAppsView.appsStore.enableDeferUpdates(AllAppsStore.DEFER_UPDATES_NEXT_DRAW)
            executor.execute {
                mAppsView.appsStore.disableDeferUpdates(AllAppsStore.DEFER_UPDATES_NEXT_DRAW)
            }
        }

        executor.attachTo(this)
    }

    fun clearPendingExecutor(executor: ViewOnDrawExecutor) {
        if (mPendingExecutor === executor) {
            mPendingExecutor = null
        }
    }

    override fun finishFirstPageBind(executor: ViewOnDrawExecutor?) {
        val property = mDragLayer.getAlphaProperty(ALPHA_INDEX_LAUNCHER_LOAD)
        if (property.value < 1) {
            val anim = ObjectAnimator.ofFloat(property, MultiValueAlpha.VALUE, 1f)
            if (executor != null) {
                anim.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        executor.onLoadAnimationCompleted()
                    }
                })
            }
            anim.start()
        } else executor?.onLoadAnimationCompleted()
    }

    /**
     * Callback saying that there aren't any more items to bind.
     *
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override fun finishBindingItems(pageBoundFirst: Int) {
        TraceHelper.beginSection("finishBindingItems")
        mWorkspace.restoreInstanceStateForRemainingPages()

        setWorkspaceLoading(false)

        val pendingResult = mPendingActivityResult
        if (pendingResult != null) {
            handleActivityResult(pendingResult.requestCode,
                pendingResult.resultCode, pendingResult.data)
            mPendingActivityResult = null
        }

        InstallShortcutReceiver.disableAndFlushInstallQueue(
            InstallShortcutReceiver.FLAG_LOADER_RUNNING, this)

        // When undoing the removal of the last item on a page, return to that page.
        // Since we are just resetting the current page without user interaction,
        // override the previous page so we don't log the page switch.
        mWorkspace.setCurrentPage(pageBoundFirst, pageBoundFirst /* overridePrevPage */)

        // Cache one page worth of icons
        viewCache.setCacheSize(R.layout.folder_application,
            mDeviceProfile.inv.numFolderColumns * mDeviceProfile.inv.numFolderRows)
        viewCache.setCacheSize(R.layout.folder_page, 2)

        TraceHelper.endSection("finishBindingItems")
    }

    private fun canRunNewAppsAnimation(): Boolean {
        val diff = System.currentTimeMillis() - mDragController.lastGestureUpTime
        return diff > (NEW_APPS_ANIMATION_INACTIVE_TIMEOUT_SECONDS * 1000)
    }

    private fun createNewAppBounceAnimation(v: View, i: Int): ValueAnimator {
        val bounceAnim = PropertyListBuilder().alpha(1f).scale(1f).build(v)
            .setDuration(InstallShortcutReceiver.NEW_SHORTCUT_BOUNCE_DURATION.toLong())
        bounceAnim.startDelay = (i * InstallShortcutReceiver.NEW_SHORTCUT_STAGGER_DELAY).toLong()
        bounceAnim.interpolator = OvershootInterpolator(BOUNCE_ANIMATION_TENSION)
        return bounceAnim
    }

    /**
     * Add the icons for all apps.
     *
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override fun bindAllApplications(apps: Array<AppInfo>) {
        mAppsView.appsStore.apps = apps
    }

    /**
     * Copies LauncherModel's map of activities to shortcut counts to Launcher's. This is necessary
     * because LauncherModel's map is updated in the background, while Launcher runs on the UI.
     */
    override fun bindDeepShortcutMap(deepShortcutMap: HashMap<ComponentKey, Int>) {
        mPopupDataProvider.setDeepShortcutMap(deepShortcutMap)
    }

    override fun bindPromiseAppProgressUpdated(app: PromiseAppInfo) {
        mAppsView.appsStore.updatePromiseAppProgress(app)
    }

    override fun bindWidgetsRestored(widgets: ArrayList<LauncherAppWidgetInfo>) {
        mWorkspace.widgetsRestored(widgets)
    }

    /**
     * Some shortcuts were updated in the background.
     * Implementation of the method from LauncherModel.Callbacks.
     *
     * @param updated list of shortcuts which have changed.
     */
    override fun bindWorkspaceItemsChanged(updated: ArrayList<WorkspaceItemInfo>) {
        if (updated.isNotEmpty()) {
            mWorkspace.updateShortcuts(updated)
        }
    }

    /**
     * Update the state of a package, typically related to install state.
     *
     * Implementation of the method from LauncherModel.Callbacks.
     */
    override fun bindRestoreItemsChange(updates: HashSet<ItemInfo>) {
        mWorkspace.updateRestoreItems(updates)
    }

    /**
     * A package was uninstalled/updated.  We take both the super set of packageNames
     * in addition to specific applications to remove, the reason being that
     * this can be called when a package is updated as well.  In that scenario,
     * we only remove specific components from the workspace and hotseat, where as
     * package-removal should clear all items by package name.
     */
    override fun bindWorkspaceComponentsRemoved(matcher: ItemInfoMatcher) {
        mWorkspace.removeItemsByMatcher(matcher)
        mDragController.onAppsRemoved(matcher)
    }

    override fun bindAllWidgets(widgets: ArrayList<WidgetListRowEntry>) {
        mPopupDataProvider.setAllWidgets(widgets)
    }

    /**
     * @param packageUser if null, refreshes all widgets and shortcuts, otherwise only
     * refreshes the widgets and shortcuts associated with the given package/user
     */
    fun refreshAndBindWidgetsForPackageUser(packageUser: PackageUserKey?) {
        mModel.refreshAndBindWidgetsAndShortcuts(packageUser)
    }

    /**
     * $ adb shell dumpsys activity com.android.launcher3.Launcher [--all]
     */
    override fun dump(
        prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?
    ) {
        super.dump(prefix, fd, writer, args)

        if (args != null && args.isNotEmpty() && TextUtils.equals(args[0], "--all")) {
            writer.println(prefix + "Workspace Items")
            for (i in 0 until mWorkspace.pageCount) {
                writer.println("$prefix  Homescreen $i")

                val layout: ViewGroup = (mWorkspace.getPageAt(i) as CellLayout).shortcutsAndWidgets
                for (j in 0 until layout.childCount) {
                    val tag = layout.getChildAt(j).tag
                    if (tag != null) {
                        writer.println("$prefix    $tag")
                    }
                }
            }

            writer.println("$prefix  Hotseat")
            val layout: ViewGroup = mHotseat!!.shortcutsAndWidgets
            for (j in 0 until layout.childCount) {
                val tag = layout.getChildAt(j).tag
                if (tag != null) {
                    writer.println("$prefix    $tag")
                }
            }
        }

        writer.println(prefix + "Misc:")
        dumpMisc(prefix + "\t", writer)
        writer.println(prefix + "\tmWorkspaceLoading=" + mWorkspaceLoading)
        writer.println(prefix + "\tmPendingRequestArgs=" + mPendingRequestArgs +
                " mPendingActivityResult=" + mPendingActivityResult)
        writer.println(prefix + "\tmRotationHelper: " + mRotationHelper)
        writer.println(prefix + "\tmAppWidgetHost.isListening: " + mAppWidgetHost.isListening)

        // Extra logging for b/116853349
        mDragLayer.dump(prefix, writer)
        mStateManager.dump(prefix, writer)

        try {
            FileLog.flushAll(writer)
        } catch (e: Exception) {
            // Ignore
        }

        mModel.dumpState(prefix, fd, writer, args)

        @Suppress("UNCHECKED_CAST")
        mLauncherCallbacks?.dump(prefix, fd, writer, args as Array<String>?)
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int
    ) {
        val shortcutInfos = ArrayList<KeyboardShortcutInfo>()
        if (isInState(NORMAL)) {
            shortcutInfos.add(KeyboardShortcutInfo(getString(R.string.all_apps_button_label),
                KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON))
            shortcutInfos.add(KeyboardShortcutInfo(getString(R.string.widget_button_text),
                KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_ON))
        }
        val currentFocus = currentFocus
        if (currentFocus != null) {
            if (CustomActionsPopup(this, currentFocus).canShow()) {
                shortcutInfos.add(KeyboardShortcutInfo(getString(R.string.custom_actions),
                    KeyEvent.KEYCODE_O, KeyEvent.META_CTRL_ON))
            }
            val tag = currentFocus.tag
            if (tag is ItemInfo && ShortcutUtil.supportsShortcuts(tag)) {
                shortcutInfos.add(KeyboardShortcutInfo(
                    getString(R.string.shortcuts_menu_with_notifications_description),
                    KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON))
            }
        }
        if (shortcutInfos.isNotEmpty()) {
            data.add(KeyboardShortcutGroup(getString(R.string.home_screen), shortcutInfos))
        }

        super.onProvideKeyboardShortcuts(data, menu, deviceId)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (event.hasModifiers(KeyEvent.META_CTRL_ON)) {
            when (keyCode) {
                KeyEvent.KEYCODE_A -> if (isInState(NORMAL)) {
                    stateManager.goToState(ALL_APPS)
                    return true
                }
                KeyEvent.KEYCODE_S -> {
                    val focusedView = currentFocus
                    if (focusedView is BubbleTextView &&
                        focusedView.tag is ItemInfo &&
                        mAccessibilityDelegate.performAction(focusedView,
                            focusedView.tag as ItemInfo,
                            LauncherAccessibilityDelegate.DEEP_SHORTCUTS)) {
                        PopupContainerWithArrow.getOpen(this)!!.requestFocus()
                        return true
                    }
                }
                KeyEvent.KEYCODE_O -> if (CustomActionsPopup(this, currentFocus).show()) {
                    return true
                }
                KeyEvent.KEYCODE_W -> if (isInState(NORMAL)) {
                    OptionsPopupView.openWidgets(this)
                    return true
                }
            }
        }
        return super.onKeyShortcut(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            // KEYCODE_MENU is sent by some tests, for example
            // LauncherJankTests#testWidgetsContainerFling. Don't just remove its handling.
            if (!mDragController.isDragging && !mWorkspace.isSwitchingState &&
                isInState(NORMAL)) {
                // Close any open floating views.
                AbstractFloatingView.closeAllOpenViews(this)

                // Setting the touch point to (-1, -1) will show the options popup in the center of
                // the screen.
                OptionsPopupView.showDefaultOptions(this, -1f, -1f)
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun returnToHomescreen() {
        super.returnToHomescreen()
        stateManager.goToState(LauncherState.NORMAL)
    }

    /**
     * Callback for listening for onResume
     */
    fun interface OnResumeCallback {
        fun onLauncherResume()
    }

    companion object {
        const val TAG = "Launcher"
        const val LOGD = false

        const val DEBUG_STRICT_MODE = false

        private const val REQUEST_CREATE_SHORTCUT = 1
        private const val REQUEST_CREATE_APPWIDGET = 5

        private const val REQUEST_PICK_APPWIDGET = 9

        private const val REQUEST_BIND_APPWIDGET = 11
        const val REQUEST_BIND_PENDING_APPWIDGET = 12
        const val REQUEST_RECONFIGURE_APPWIDGET = 13

        private const val REQUEST_PERMISSION_CALL_PHONE = 14

        private const val BOUNCE_ANIMATION_TENSION = 1.3f

        /**
         * IntentStarter uses request codes starting with this. This must be greater than all
         * activity request codes used internally.
         */
        const val REQUEST_LAST = 100

        // Type: int
        private const val RUNTIME_STATE_CURRENT_SCREEN = "launcher.current_screen"
        // Type: int
        private const val RUNTIME_STATE = "launcher.state"
        // Type: PendingRequestArgs
        private const val RUNTIME_STATE_PENDING_REQUEST_ARGS = "launcher.request_args"
        // Type: int
        private const val RUNTIME_STATE_PENDING_REQUEST_CODE = "launcher.request_code"
        // Type: ActivityResultInfo
        private const val RUNTIME_STATE_PENDING_ACTIVITY_RESULT = "launcher.activity_result"
        // Type: SparseArray<Parcelable>
        private const val RUNTIME_STATE_WIDGET_PANEL = "launcher.widget_panel"
        const val ON_CREATE_EVT = "Launcher.onCreate"
        private const val ON_START_EVT = "Launcher.onStart"
        private const val ON_RESUME_EVT = "Launcher.onResume"

        private const val ON_ACTIVITY_RESULT_ANIMATION_DELAY = 500

        // How long to wait before the new-shortcut animation automatically pans the workspace
        @VisibleForTesting
        const val NEW_APPS_PAGE_MOVE_DELAY = 500
        private const val NEW_APPS_ANIMATION_INACTIVE_TIMEOUT_SECONDS = 5
        @VisibleForTesting
        const val NEW_APPS_ANIMATION_DELAY = 500

        private const val APPS_VIEW_ALPHA_CHANNEL_INDEX = 1
        private const val SCRIM_VIEW_ALPHA_CHANNEL_INDEX = 0

        @JvmStatic
        fun getLauncher(context: Context?): Launcher = fromContext(context)

        /**
         * Just a wrapper around the type cast to allow easier tracking of calls.
         */
        @JvmStatic
        @Suppress("UNCHECKED_CAST")
        fun <T : Launcher> cast(activityContext: ActivityContext): T = activityContext as T
    }
}
