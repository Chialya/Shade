package amirz.shade

import android.os.Bundle
import com.android.launcher3.Launcher
import amirz.shade.customization.ShadeStyle

class ShadeLauncher : Launcher() {
    private enum class State {
        PAUSED,
        RECREATE_DEFERRED,
        KILL_DEFERRED,
        RESUMED
    }

    val callbacks = ShadeLauncherCallbacks(this)
    private var mState = State.PAUSED

    init {
        setLauncherCallbacks(callbacks)
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        CrashLogger.install(this)
        ShadeRestarter.cancelRestart(this)
        ShadeFont.override(this)
        ShadeStyle.override(this)
        super.onCreate(savedInstanceState)
    }

    override fun setTheme(resid: Int) {
        CrashLogger.install(this)
        super.setTheme(resid)
        ShadeStyle.overrideShape(this)
        ShadeFont.override(this)
    }

    public override fun onResume() {
        super.onResume()
        if (mState == State.KILL_DEFERRED) {
            ShadeRestarter.initiateRestart(this)
        } else if (mState == State.RECREATE_DEFERRED) {
            super.recreate()
        }
        mState = State.RESUMED
        WallpaperProbe.run(this)
    }

    override fun recreate() {
        if (mState == State.RESUMED) {
            super.recreate()
        } else if (mState != State.KILL_DEFERRED) {
            mState = State.RECREATE_DEFERRED
        }
    }

    fun kill() {
        if (mState == State.RESUMED) {
            ShadeRestarter.initiateRestart(this)
        } else {
            mState = State.KILL_DEFERRED
        }
    }

    public override fun onPause() {
        super.onPause()
        mState = State.PAUSED
    }
}
