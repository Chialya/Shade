package amirz.shade.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.android.launcher3.R
import com.android.launcher3.ResourceUtils
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.util.Themes
import com.android.searchlauncher.SmartspaceHostView
import kotlin.math.max

class ThemedSmartspaceHostView(context: Context) : SmartspaceHostView(context) {
    private val mDefaultSize = HashMap<ViewGroup.LayoutParams, IntArray>()
    private var mDstv: DoubleShadowTextView? = null

    fun setSampleDoubleShadowTextView(dstv: DoubleShadowTextView) {
        mDstv = dstv
        //overrideView();
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        //Log.d(TAG, "updateAppWidget");
        //if (mDstv != null) {
        //    overrideView();
        //}
    }

    @Suppress("unused")
    private fun overrideView() {
        val context = context
        val textColor = Themes.getAttrColor(context, R.attr.workspaceTextColor)
        val dividerSize = context.resources.getDimensionPixelSize(R.dimen.smartspaceDivider) + 1

        if (childCount == 1) {
            val topLevel = getChildAt(0)
            if (topLevel is RelativeLayout) {
                if (topLevel.childCount == 1) {
                    val internal = topLevel.getChildAt(0)
                    if (internal is LinearLayout) {
                        if (internal.childCount == 2 &&
                                internal.orientation == LinearLayout.VERTICAL) {
                            overrideLayout(internal)
                        }
                    }
                }
            }
        }

        overrideView(this, textColor, dividerSize)
    }

    private fun overrideLayout(l: LinearLayout) {
        val llp = l.layoutParams
        llp.height = MATCH_PARENT
        l.layoutParams = llp
        l.clipChildren = false

        val topView = l.getChildAt(0)
        val bottomView = l.getChildAt(1)
        if (topView is LinearLayout && bottomView is LinearLayout) {
            val lp = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            lp.gravity = Gravity.BOTTOM
            for (i in 0 until topView.childCount) {
                topView.getChildAt(i).layoutParams = lp
            }

            val context = context
            if (Themes.getAttrBoolean(context, R.attr.isWorkspaceDarkText) &&
                    bottomView.childCount > 0) {
                val v = bottomView.getChildAt(0)
                if (v is ImageView) {
                    val textColor = Themes.getAttrColor(context, R.attr.workspaceTextColor)
                    v.setColorFilter(textColor)
                }
            }

            val toplp = topView.layoutParams as LinearLayout.LayoutParams
            toplp.weight = 1f
            toplp.setMargins(0, 0, 0, 0)
            topView.layoutParams = toplp

            val bottomlp = bottomView.layoutParams as LinearLayout.LayoutParams
            bottomlp.weight = 1f
            bottomlp.setMargins(0, 0, 0, 0)
            bottomView.layoutParams = bottomlp
        }
    }

    private fun replaceTextView(tv: TextView): TextView {
        val dstv = mDstv
        if (dstv != null) {
            val textAlpha = Color.alpha(tv.currentTextColor)
            if (Themes.getAttrBoolean(context, R.attr.isWorkspaceDarkText)) {
                tv.paint.clearShadowLayer()
            } else {
                tv.paint.setShadowLayer(dstv.mShadowInfo.ambientShadowBlur, 0f, 0f,
                    setColorAlphaBound(dstv.mShadowInfo.ambientShadowColor, textAlpha))
            }
            tv.letterSpacing = dstv.letterSpacing
            tv.setTextColor(dstv.textColors)
            tv.maxLines = dstv.maxLines
            tv.ellipsize = dstv.ellipsize
            tv.typeface = dstv.typeface
        }
        val minPadding = context.resources.getDimensionPixelSize(R.dimen.text_vertical_padding)
        tv.setPadding(tv.paddingLeft, max(tv.paddingTop, minPadding),
            tv.paddingRight, max(tv.paddingBottom, minPadding))
        tv.setHorizontallyScrolling(true)
        return tv

        // We do not have to clone the textView, since we are not using the double shadow.
        //return mDstv == null
        //        ? tv
        //        : mDstv.cloneTextView(tv);
    }

    private fun overrideView(v: View, textColor: Int, maxDividerSize: Int) {
        if (v !is ViewGroup) {
            return
        }

        v.clipChildren = false
        for (i in 0 until v.childCount) {
            val vc = v.getChildAt(i)
            if (vc is TextView) {
                replaceTextView(vc)
                //ViewGroup.LayoutParams lp = vc.getLayoutParams();
                //vg.removeViewAt(i);
                //vg.addView(replaceTextView((TextView) vc), i, lp);
            } else if (vc is ImageView) {
                val lp = vc.layoutParams
                val size = mDefaultSize[lp]
                if (size != null) {
                    lp.width = size[0]
                    lp.height = size[1]
                } else {
                    mDefaultSize[lp] = intArrayOf(lp.width, lp.height)
                }

                if (lp.height <= maxDividerSize || lp.width <= maxDividerSize) {
                    vc.setBackgroundColor(textColor)
                } else {
                    val d = vc.drawable
                    if (d is BitmapDrawable) {
                        val bm = d.bitmap
                        val context = context
                        val shadowActive = !Themes.getAttrBoolean(context, R.attr.isWorkspaceDarkText)
                        val shadowSize = ResourceUtils.pxFromDp(if (shadowActive) 2f else 1f,
                            context.resources.displayMetrics)

                        val result = Bitmap.createBitmap(bm.width + 2 * shadowSize,
                            bm.height + 2 * shadowSize, Bitmap.Config.ARGB_8888)
                        result.density = bm.density

                        val canvas = Canvas()
                        canvas.setBitmap(result)
                        canvas.translate(shadowSize.toFloat(), shadowSize.toFloat())

                        val li = LauncherIcons.obtain(context)
                        li.getShadowGenerator().recreateIcon(
                            bm,
                            BlurMaskFilter(shadowSize.toFloat(), BlurMaskFilter.Blur.NORMAL),
                            0x64,
                            0x7C,
                            canvas)
                        li.recycle()

                        vc.setImageBitmap(result)
                        lp.height = (lp.height.toFloat() * result.height / bm.height).toInt()
                        lp.width = (lp.width.toFloat() * result.width / bm.width).toInt()
                    }
                }
            } else {
                overrideView(vc, textColor, maxDividerSize)
            }
        }
    }
}
