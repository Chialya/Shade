package com.android.launcher3.settings

import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import amirz.shade.customization.GesturePrefs
import com.android.launcher3.R
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.util.SecureSettingsObserver
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * Guided page for permissions that Android restricts for apps installed outside the Play Store
 * ("restricted settings"): numbered step cards with direct buttons to the right system pages.
 */
class PermissionGuideFragment : Fragment() {

    private var mAccessStatus: TextView? = null
    private var mBadgingStatus: TextView? = null
    private var mServiceStatus: TextView? = null
    private var mService: ComponentName? = null
    private val mAnimators: MutableList<ValueAnimator> = ArrayList()

    // ---- Page ----

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val args = requireArguments()
        val type = args.getString(ARG_TYPE)
        val dots = TYPE_DOTS == type

        val scroll = NestedScrollView(ctx)
        val list = LinearLayout(ctx)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(8), dp(16), dp(6))
        scroll.addView(list)

        val cards: MutableList<LinearLayout> = ArrayList()
        if (TYPE_GESTURES_INFO == type) {
            val c = LinearLayout(ctx)
            c.orientation = LinearLayout.VERTICAL
            c.setPadding(dp(20), dp(8), dp(20), dp(18))
            for (res in intArrayOf(
                R.string.gestures_info_double_tap,
                R.string.gestures_info_swipe_down, R.string.gestures_info_swipe_up,
                R.string.gestures_info_swipe_hold
            )) {
                // Hanging indent: the line after the colon starts under the text, not the bullet.
                val line = body(ctx, "")
                val text = getText(res)
                val s = SpannableString(text)
                val indent = Math.round(line.paint.measureText("• "))
                s.setSpan(
                    LeadingMarginSpan.Standard(0, indent), 0, s.length,
                    Spanned.SPAN_INCLUSIVE_INCLUSIVE
                )
                line.text = s
                (line.layoutParams as LinearLayout.LayoutParams).marginStart = 0
                val key = when (res) {
                    R.string.gestures_info_double_tap -> GesturePrefs.DOUBLE_TAP
                    R.string.gestures_info_swipe_down -> GesturePrefs.SWIPE_DOWN
                    R.string.gestures_info_swipe_hold -> GesturePrefs.SWIPE_HOLD
                    else -> null // Schublade per Wischen bleibt immer an.
                }
                if (key == null) {
                    c.addView(line)
                } else {
                    // Zeile mit Schalter rechts: einzelne Geste ein-/ausschalten.
                    val row = LinearLayout(ctx)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    // Ohne Grundlinien-Ausrichtung: Textblock (2 Zeilen) und Schalter sitzen
                    // gemeinsam mittig, nichts wird abgeschnitten.
                    row.isBaselineAligned = false
                    row.setPadding(0, dp(6), 0, dp(6))
                    line.layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    val toggle = MaterialSwitch(ctx)
                    toggle.isChecked = GesturePrefs.isOn(ctx, key)
                    toggle.setOnCheckedChangeListener { _, on -> GesturePrefs.set(ctx, key, on) }
                    row.addView(line)
                    row.addView(toggle)
                    c.addView(row)
                }
            }
            cards.add(c)
        } else if (dots) {
            val c1 = card(
                ctx, 1,
                activateTitle(getString(R.string.guide_notification_access_switch))
            )
            c1.addView(body(ctx, getText(R.string.guide_tap_even_if_grey)))
            c1.addView(shimmerButton(ctx) { openNotificationAccess(ctx) })
            val accessStatus = body(ctx, "")
            mAccessStatus = accessStatus
            c1.addView(accessStatus)
            cards.add(c1)

            cards.add(restrictedCard(ctx, 2))

            val c3 = card(
                ctx, 3,
                activateTitle(getString(R.string.guide_badging_switch_title))
            )
            c3.addView(shimmerButton(ctx) { openBadgingSetting(ctx) })
            val badgingStatus = body(ctx, "")
            mBadgingStatus = badgingStatus
            c3.addView(badgingStatus)
            cards.add(c3)
        } else {
            val component = args.getString(ARG_SERVICE)
            mService = if (component == null) null else ComponentName.unflattenFromString(component)
            val c1 = card(
                ctx, 1,
                activateTitle(getString(R.string.dt2s_service_name))
            )
            c1.addView(body(ctx, getText(R.string.guide_tap_even_if_grey)))
            c1.addView(shimmerButton(ctx) { openAccessibilitySettings(ctx, component) })
            val serviceStatus = body(ctx, "")
            mServiceStatus = serviceStatus
            c1.addView(serviceStatus)
            cards.add(c1)

            cards.add(restrictedCard(ctx, 2))
        }

        val big = dp(24)
        val small = dp(4)
        for (i in cards.indices) {
            val top = (if (i == 0) big else small).toFloat()
            val bottom = (if (i == cards.size - 1) big else small).toFloat()
            val bg = GradientDrawable()
            bg.setColor(
                MaterialColors.getColor(
                    ctx,
                    com.google.android.material.R.attr.colorSurfaceBright, Color.WHITE
                )
            )
            bg.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            val c = cards[i]
            c.background = bg
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(2)
            list.addView(c, lp)
        }
        return scroll
    }

    override fun onPause() {
        super.onPause()
        for (a in mAnimators) {
            a.cancel()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mAnimators.clear()
    }

    override fun onResume() {
        super.onResume()
        for (a in mAnimators) {
            a.start()
        }
        // The user changes the switches in the system settings and comes back here.
        val ctx = requireContext()
        mAccessStatus?.text = status(ctx, isNotificationAccessGranted(ctx))
        mBadgingStatus?.text = status(ctx, isBadgingEnabled(ctx))
        mServiceStatus?.text = status(
            ctx,
            mService != null && isAccessibilityServiceEnabled(ctx, mService!!)
        )
    }

    private fun status(ctx: Context, on: Boolean): CharSequence {
        val label = getString(R.string.guide_status)
        val value = getString(if (on) R.string.guide_status_on else R.string.guide_status_off)
        val s = SpannableString("$label $value")
        val night = isNight(ctx)
        val color = if (on)
            (if (night) 0xFF81C784.toInt() else 0xFF2E7D32.toInt())
        else
            (if (night) 0xFFFF6E6E.toInt() else 0xFFD32F2F.toInt())
        s.setSpan(
            ForegroundColorSpan(color), label.length + 1, s.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return s
    }

    /** "Aktiviere:" and, on the next line, the bold system label kept on one line.  */
    private fun activateTitle(label: String): CharSequence {
        val sb = SpannableStringBuilder(
            getString(R.string.guide_activate_label)
        ).append('\n')
        val start = sb.length
        sb.append(label.replace(' ', ' ').replace('-', '‑'))
        sb.setSpan(
            StyleSpan(Typeface.BOLD), start, sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return sb
    }

    /** Card "Does this message appear?": screenshot, "Open: [App info]", menu entry.  */
    private fun restrictedCard(ctx: Context, number: Int): LinearLayout {
        val c = card(ctx, number, getString(R.string.guide_warning_question))
        c.addView(warningImage(ctx))

        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val open = body(ctx, getString(R.string.guide_open_label))
        val olp = open.layoutParams as LinearLayout.LayoutParams
        olp.topMargin = 0
        olp.marginStart = 0
        olp.marginEnd = dp(8)
        row.addView(open)
        val appInfo = button(ctx, R.string.guide_app_info_button) { openAppInfo(ctx) }
        val blp = appInfo.layoutParams as LinearLayout.LayoutParams
        blp.topMargin = 0
        blp.marginStart = 0
        row.addView(appInfo)
        val and = body(ctx, getString(R.string.guide_open_and))
        val alp = and.layoutParams as LinearLayout.LayoutParams
        alp.topMargin = 0
        alp.marginStart = dp(8)
        row.addView(and)
        val rlp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        rlp.topMargin = dp(10)
        rlp.marginStart = dp(38)
        c.addView(row, rlp)

        c.addView(body(ctx, getText(R.string.guide_menu_choose)))
        return c
    }

    private fun warningImage(ctx: Context): ShapeableImageView {
        val img = ShapeableImageView(ctx)
        img.setImageResource(R.drawable.restricted_settings_warning)
        img.adjustViewBounds = true
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        img.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCornerSizes(dp(22).toFloat()).build()
        img.contentDescription = getString(R.string.guide_warning_image_desc)
        val lp = LinearLayout.LayoutParams(
            dp(250), ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(12)
        lp.marginStart = dp(38)
        img.layoutParams = lp
        return img
    }

    /** "› aktivieren ‹" with a white light sweeping over the word every few seconds.  */
    private fun shimmerButton(ctx: Context, click: View.OnClickListener): MaterialButton {
        val b = button(ctx, R.string.guide_activate_button, click)
        val word = getString(R.string.guide_activate_button)
        val text = SpannableString("›  $word  ‹")
        val primary = MaterialColors.getColor(
            ctx,
            androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY
        )
        val onPrimary = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnPrimary, Color.WHITE
        )
        val base = ColorUtils.blendARGB(onPrimary, primary, 0.2f)
        val width = b.paint.measureText(text.toString())
        val shader = LinearGradient(
            0f, 0f, width / 2, 0f,
            intArrayOf(base, Color.WHITE, base), floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        val matrix = Matrix()
        val start = 3
        text.setSpan(object : CharacterStyle() {
            override fun updateDrawState(tp: TextPaint) {
                tp.shader = shader
            }
        }, start, start + word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.text = text
        b.setTextColor(base)

        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 2600
        anim.repeatCount = ValueAnimator.INFINITE
        anim.addUpdateListener { a ->
            val f = a.animatedFraction
            // Sweep during the first 60 %, then rest outside the word.
            val x = if (f < 0.6f) -width / 2 + (f / 0.6f) * width * 1.5f else width
            matrix.setTranslate(x, 0f)
            shader.setLocalMatrix(matrix)
            b.invalidate()
        }
        mAnimators.add(anim)
        return b
    }

    private fun card(ctx: Context, number: Int, title: CharSequence): LinearLayout {
        val c = LinearLayout(ctx)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(20), dp(18), dp(20), dp(18))

        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val num = TextView(ctx)
        num.text = number.toString()
        num.gravity = Gravity.CENTER
        num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        num.typeface = Typeface.DEFAULT_BOLD
        num.setTextColor(
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorOnPrimary, Color.WHITE
            )
        )
        val circle = GradientDrawable()
        circle.shape = GradientDrawable.OVAL
        circle.setColor(
            MaterialColors.getColor(
                ctx,
                androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY
            )
        )
        num.background = circle
        val nlp = LinearLayout.LayoutParams(dp(28), dp(28))
        nlp.marginEnd = dp(10)
        row.addView(num, nlp)

        val t = TextView(ctx)
        t.text = title
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        t.setTextColor(
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorOnSurface, Color.BLACK
            )
        )
        row.addView(
            t, LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        )
        c.addView(row)
        return c
    }

    private fun body(ctx: Context, text: CharSequence): TextView {
        val t = TextView(ctx)
        t.text = text
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        t.setLineSpacing(0f, 1.2f)
        t.setTextColor(
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY
            )
        )
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(10)
        lp.marginStart = dp(38)
        t.layoutParams = lp
        return t
    }

    private fun button(ctx: Context, text: Int, click: View.OnClickListener): MaterialButton {
        val b = MaterialButton(ctx)
        b.setText(text)
        b.setOnClickListener(click)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(10)
        lp.marginStart = dp(38)
        b.layoutParams = lp
        return b
    }

    private fun dp(value: Int): Int {
        return Math.round(value * resources.displayMetrics.density)
    }

    companion object {
        const val ARG_TYPE = "guide_type"
        /** Flattened component name of the accessibility service (type gestures).  */
        const val ARG_SERVICE = "guide_service"
        const val TYPE_GESTURES = "gestures"
        const val TYPE_DOTS = "dots"
        /** Info page: what the home screen gestures do.  */
        const val TYPE_GESTURES_INFO = "gestures_info"

        // ---- Status checks (official APIs where available) ----

        @JvmStatic
        fun isNotificationAccessGranted(context: Context): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java)
            return nm != null && nm.isNotificationListenerAccessGranted(
                ComponentName(context, NotificationListener::class.java)
            )
        }

        /** System switch "Notification dot on app icon".  */
        @JvmStatic
        fun isBadgingEnabled(context: Context): Boolean {
            return Settings.Secure.getInt(
                context.contentResolver,
                SecureSettingsObserver.NOTIFICATION_BADGING, 1
            ) == 1
        }

        @JvmStatic
        fun isAccessibilityServiceEnabled(context: Context, cn: ComponentName): Boolean {
            val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
            for (info in am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            )) {
                val si = info.resolveInfo.serviceInfo
                if (cn == ComponentName(si.packageName, si.name)) {
                    return true
                }
            }
            return false
        }

        /** "Berechtigung fehlt" with the last word in the error colour, for settings rows.  */
        @JvmStatic
        fun missingPermissionSummary(context: Context): CharSequence {
            val text = context.getString(R.string.permission_missing)
            val word = context.getString(R.string.permission_missing_word)
            val s = SpannableString(text)
            val start = text.lastIndexOf(word)
            if (start >= 0) {
                // A clear, bright red (the palette's error colour is too dark to stand out).
                s.setSpan(
                    ForegroundColorSpan(
                        if (isNight(context)) 0xFFFF6E6E.toInt() else 0xFFD32F2F.toInt()
                    ),
                    start, start + word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                s.setSpan(
                    StyleSpan(Typeface.BOLD),
                    start, start + word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            return s
        }

        private fun isNight(context: Context): Boolean {
            return ((context.resources.configuration.uiMode
                    and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
        }

        // ---- System pages ----

        @JvmStatic
        fun openNotificationAccess(context: Context) {
            val cn = ComponentName(context, NotificationListener::class.java)
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        cn.flattenToString()
                    )
            )
        }

        /** Same page the settings entry opened before (system action string, no public constant). */
        @JvmStatic
        fun openBadgingSetting(context: Context) {
            val args = Bundle()
            args.putString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, "notification_badging")
            context.startActivity(
                Intent("android.settings.NOTIFICATION_SETTINGS")
                    .putExtra(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, "notification_badging")
                    .putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGS, args)
            )
        }

        /** Accessibility settings with Shade's service highlighted.  */
        @JvmStatic
        fun openAccessibilitySettings(context: Context, component: String?) {
            val args = Bundle()
            args.putString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, component)
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .putExtra(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, component)
                    .putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGS, args)
            )
        }

        private fun openAppInfo(context: Context) {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                )
            )
        }
    }
}
