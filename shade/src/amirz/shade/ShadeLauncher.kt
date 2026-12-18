package amirz.shade

import android.os.Bundle
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import amirz.shade.customization.DotColorPref
import amirz.shade.customization.LabelPrefs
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
    private var mDotColor: String? = null
    private var mLabelState = 0

    init {
        setLauncherCallbacks(callbacks)
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        CrashLogger.install(this)
        ShadeRestarter.cancelRestart(this)
        ShadeFont.override(this)
        ShadeStyle.override(this)
        mLabelState = labelState()
        super.onCreate(savedInstanceState)
    }

    private fun labelState(): Int =
        (if (LabelPrefs.drawerTwoLines(this)) 1 else 0) or
            (if (LabelPrefs.homeLabels(this)) 2 else 0)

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
        // Anzeige der App-Namen geändert: Layout wird beim Start berechnet, daher Neustart.
        if (labelState() != mLabelState) {
            ShadeRestarter.initiateRestart(this)
            return
        }
        // Punktfarbe in den Einstellungen geändert: Ansichten neu zeichnen.
        val dotColor = Utilities.getPrefs(this).getString(DotColorPref.KEY, DotColorPref.AUTO)
        if (dotColor != mDotColor) {
            mDotColor = dotColor
            DotColorPref.invalidateTree(window.decorView)
        }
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
