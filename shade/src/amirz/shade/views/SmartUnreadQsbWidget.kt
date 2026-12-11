package amirz.shade.views

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import com.android.launcher3.R
import com.android.searchlauncher.SmartspaceQsbWidget
import amirz.unread.UnreadSession

class SmartUnreadQsbWidget @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SmartspaceQsbWidget(context, attrs, defStyleAttr), UnreadSession.OnUpdateListener {
    private val mUnread: UnreadSession = UnreadSession.getInstance(context)
    private lateinit var mSmartspaceView: FrameLayout
    private lateinit var mUnreadView: View
    private lateinit var mUnreadTitle: DoubleShadowTextView
    private lateinit var mUnreadSubtitle: DoubleShadowTextView

    public override fun onFinishInflate() {
        super.onFinishInflate()
        mSmartspaceView = findViewById(R.id.smartspace_view)
        mUnreadView = findViewById(R.id.unread_view)
        mUnreadTitle = mUnreadView.findViewById(R.id.shadespace_title)
        mUnreadSubtitle = mUnreadView.findViewById(R.id.shadespace_subtitle)

        val vc = mSmartspaceView.getChildAt(0)
        if (vc is ThemedSmartspaceHostView) {
            vc.setSampleDoubleShadowTextView(mUnreadSubtitle)
        }
    }

    public override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mUnread.addUpdateListener(this)
        onUpdateAvailable()
    }

    public override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mUnread.removeUpdateListener(this)
    }

    override fun onUpdateAvailable() {
        val event = mUnread.getEvent()
        mUnreadView.setOnClickListener(event.onClickListener)
        mUnreadView.setOnLongClickListener(event.onLongClickListener)

        val text = event.text
        if (text.size > 1) {
            mSmartspaceView.visibility = View.GONE
            mUnreadView.visibility = View.VISIBLE

            val top = text[0]
            var bottom = text[1]
            if (text.size > 2) {
                bottom = context.getString(R.string.shadespace_subtext_double, bottom, text[2])
            }

            mUnreadTitle.text = top
            mUnreadSubtitle.text = bottom
        } else {
            mUnreadView.visibility = View.GONE
            mSmartspaceView.visibility = View.VISIBLE
        }
    }
}
