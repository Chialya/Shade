package com.android.launcher3.settings;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import com.android.launcher3.R;
import com.android.launcher3.notification.NotificationListener;
import com.android.launcher3.util.SecureSettingsObserver;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.ArrayList;
import java.util.List;

/**
 * Guided page for permissions that Android restricts for apps installed outside the Play Store
 * ("restricted settings"): numbered step cards with direct buttons to the right system pages.
 */
public class PermissionGuideFragment extends Fragment {

    public static final String ARG_TYPE = "guide_type";
    /** Flattened component name of the accessibility service (type gestures). */
    public static final String ARG_SERVICE = "guide_service";
    public static final String TYPE_GESTURES = "gestures";
    public static final String TYPE_DOTS = "dots";
    /** Info page: what the home screen gestures do. */
    public static final String TYPE_GESTURES_INFO = "gestures_info";

    private TextView mAccessStatus;
    private TextView mBadgingStatus;

    // ---- Status checks (official APIs where available) ----

    public static boolean isNotificationAccessGranted(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        return nm != null && nm.isNotificationListenerAccessGranted(
                new ComponentName(context, NotificationListener.class));
    }

    /** System switch "Notification dot on app icon". */
    public static boolean isBadgingEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(),
                SecureSettingsObserver.NOTIFICATION_BADGING, 1) == 1;
    }

    public static boolean isAccessibilityServiceEnabled(Context context, ComponentName cn) {
        AccessibilityManager am = context.getSystemService(AccessibilityManager.class);
        if (am == null) {
            return false;
        }
        for (AccessibilityServiceInfo info : am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            ServiceInfo si = info.getResolveInfo().serviceInfo;
            if (cn.equals(new ComponentName(si.packageName, si.name))) {
                return true;
            }
        }
        return false;
    }

    /** "Berechtigung fehlt" with the last word in the error colour, for settings rows. */
    public static CharSequence missingPermissionSummary(Context context) {
        String text = context.getString(R.string.permission_missing);
        String word = context.getString(R.string.permission_missing_word);
        SpannableString s = new SpannableString(text);
        int start = text.lastIndexOf(word);
        if (start >= 0) {
            // A clear, bright red (the palette's error colour is too dark to stand out).
            s.setSpan(new ForegroundColorSpan(isNight(context) ? 0xFFFF6E6E : 0xFFD32F2F),
                    start, start + word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD),
                    start, start + word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private static boolean isNight(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    // ---- System pages ----

    public static void openNotificationAccess(Context context) {
        ComponentName cn = new ComponentName(context, NotificationListener.class);
        context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        cn.flattenToString()));
    }

    /** Same page the settings entry opened before (system action string, no public constant). */
    public static void openBadgingSetting(Context context) {
        Bundle args = new Bundle();
        args.putString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, "notification_badging");
        context.startActivity(new Intent("android.settings.NOTIFICATION_SETTINGS")
                .putExtra(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, "notification_badging")
                .putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGS, args));
    }

    /** Accessibility settings with Shade's service highlighted. */
    public static void openAccessibilitySettings(Context context, String component) {
        Bundle args = new Bundle();
        args.putString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, component);
        context.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, component)
                .putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGS, args));
    }

    private static void openAppInfo(Context context) {
        context.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.getPackageName(), null)));
    }

    // ---- Page ----

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
            Bundle savedInstanceState) {
        Context ctx = requireContext();
        Bundle args = requireArguments();
        String type = args.getString(ARG_TYPE);
        boolean dots = TYPE_DOTS.equals(type);

        NestedScrollView scroll = new NestedScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(6));
        scroll.addView(list);

        List<LinearLayout> cards = new ArrayList<>();
        if (TYPE_GESTURES_INFO.equals(type)) {
            LinearLayout c = new LinearLayout(ctx);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(20), dp(8), dp(20), dp(18));
            for (int res : new int[] {R.string.gestures_info_double_tap,
                    R.string.gestures_info_swipe_down, R.string.gestures_info_swipe_up}) {
                TextView line = body(ctx, getText(res));
                ((LinearLayout.LayoutParams) line.getLayoutParams()).setMarginStart(0);
                c.addView(line);
            }
            cards.add(c);
        } else if (dots) {
            LinearLayout c1 = card(ctx, 1, getString(R.string.guide_activate,
                    getString(R.string.guide_notification_access_switch)));
            mAccessStatus = body(ctx, "");
            c1.addView(mAccessStatus);
            c1.addView(button(ctx, R.string.guide_open_setting,
                    v -> openNotificationAccess(ctx)));
            cards.add(c1);

            LinearLayout c2 = card(ctx, 2, getString(R.string.guide_activate,
                    getString(R.string.guide_badging_switch)));
            mBadgingStatus = body(ctx, "");
            c2.addView(mBadgingStatus);
            c2.addView(button(ctx, R.string.guide_open_setting, v -> openBadgingSetting(ctx)));
            cards.add(c2);

            cards.add(warningCard(ctx, 3));
            cards.add(card(ctx, 4, getString(R.string.guide_repeat_1_2)));
        } else {
            String component = args.getString(ARG_SERVICE);
            LinearLayout c1 = card(ctx, 1, getString(R.string.guide_activate,
                    getString(R.string.dt2s_service_name)));
            c1.addView(button(ctx, R.string.guide_open_accessibility,
                    v -> openAccessibilitySettings(ctx, component)));
            cards.add(c1);
            cards.add(warningCard(ctx, 2));
            cards.add(card(ctx, 3, getString(R.string.guide_repeat_1)));
        }

        int big = dp(24);
        int small = dp(4);
        for (int i = 0; i < cards.size(); i++) {
            float top = i == 0 ? big : small;
            float bottom = i == cards.size() - 1 ? big : small;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(MaterialColors.getColor(ctx,
                    com.google.android.material.R.attr.colorSurfaceBright, Color.WHITE));
            bg.setCornerRadii(new float[] {top, top, top, top, bottom, bottom, bottom, bottom});
            LinearLayout c = cards.get(i);
            c.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(2);
            list.addView(c, lp);
        }
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        // The user changes the switches in the system settings and comes back here.
        Context ctx = requireContext();
        if (mAccessStatus != null) {
            mAccessStatus.setText(status(ctx, isNotificationAccessGranted(ctx)));
        }
        if (mBadgingStatus != null) {
            mBadgingStatus.setText(status(ctx, isBadgingEnabled(ctx)));
        }
    }

    private CharSequence status(Context ctx, boolean on) {
        String label = getString(R.string.guide_status);
        String value = getString(on ? R.string.guide_status_on : R.string.guide_status_off);
        SpannableString s = new SpannableString(label + " " + value);
        boolean night = isNight(ctx);
        int color = on
                ? (night ? 0xFF81C784 : 0xFF2E7D32)
                : (night ? 0xFFFF6E6E : 0xFFD32F2F);
        s.setSpan(new ForegroundColorSpan(color), label.length() + 1, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Card "Does this message appear?" with the screenshot and the App info button. */
    private LinearLayout warningCard(Context ctx, int number) {
        LinearLayout c = card(ctx, number, getString(R.string.guide_warning_question));
        ShapeableImageView img = new ShapeableImageView(ctx);
        img.setImageResource(R.drawable.restricted_settings_warning);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setShapeAppearanceModel(ShapeAppearanceModel.builder()
                .setAllCornerSizes(dp(22)).build());
        img.setContentDescription(getString(R.string.guide_warning_image_desc));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(250), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.setMarginStart(dp(38));
        c.addView(img, lp);
        c.addView(body(ctx, getText(R.string.guide_warning_close)));
        c.addView(body(ctx, getText(R.string.guide_open_app_info_text)));
        c.addView(body(ctx, getText(R.string.guide_allow_restricted)));
        c.addView(button(ctx, R.string.guide_open_app_info, v -> openAppInfo(ctx)));
        return c;
    }

    private LinearLayout card(Context ctx, int number, String title) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(20), dp(18), dp(20), dp(18));

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView num = new TextView(ctx);
        num.setText(String.valueOf(number));
        num.setGravity(Gravity.CENTER);
        num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setTextColor(MaterialColors.getColor(ctx,
                com.google.android.material.R.attr.colorOnPrimary, Color.WHITE));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(MaterialColors.getColor(ctx,
                androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY));
        num.setBackground(circle);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(28), dp(28));
        nlp.setMarginEnd(dp(10));
        row.addView(num, nlp);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(MaterialColors.getColor(ctx,
                com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(row);
        return c;
    }

    private TextView body(Context ctx, CharSequence text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setLineSpacing(0, 1.2f);
        t.setTextColor(MaterialColors.getColor(ctx,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.setMarginStart(dp(38));
        t.setLayoutParams(lp);
        return t;
    }

    private MaterialButton button(Context ctx, int text, View.OnClickListener click) {
        MaterialButton b = new MaterialButton(ctx);
        b.setText(text);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.setMarginStart(dp(38));
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
