package amirz.shortcut;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.R;
import com.android.launcher3.util.Executors;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import amirz.shade.ShadeFont;
import amirz.shade.customization.ShadeStyle;

/**
 * "Aktivität auswählen": lists the exported pages (activities) of all apps, grouped by app,
 * and returns a pinned shortcut to the chosen page via {@link ShortcutManager}.
 */
public class CreateShortcut extends AppCompatActivity {

    /** One app with its pages. */
    private static final class Group {
        String appLabel;
        Drawable appIcon;
        final List<Page> pages = new ArrayList<>();
    }

    /** One page (activity) of an app. */
    private static final class Page {
        ComponentName component;
        String label;
        String className;
        ResolveInfo info;
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_PAGE = 1;

    private final List<Group> mGroups = new ArrayList<>();
    /** Flat list of the visible rows: Group (header) or Page. */
    private final List<Object> mRows = new ArrayList<>();
    private Adapter mAdapter;
    private String mQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ShadeFont.override(this);
        ShadeStyle.override(this);
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.create_shortcut_activity);

        Toolbar toolbar = findViewById(R.id.shortcut_toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof android.widget.ImageButton) {
                child.setBackgroundResource(R.drawable.settings_back_background);
            }
        }

        RecyclerView list = findViewById(R.id.shortcut_list);
        View appBar = findViewById(R.id.shortcut_app_bar);
        findViewById(R.id.shortcut_root).setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(bars.left, 0, bars.right, 0);
            appBar.setPadding(0, bars.top, 0, 0);
            list.setPadding(0, dp(8), 0, bars.bottom + dp(6));
            return WindowInsets.CONSUMED;
        });

        mAdapter = new Adapter();
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(mAdapter);

        EditText search = findViewById(R.id.shortcut_search);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                mQuery = s.toString().trim().toLowerCase(Locale.getDefault());
                updateRows();
            }
        });

        Executors.UI_HELPER_EXECUTOR.execute(() -> {
            List<Group> groups = loadGroups();
            runOnUiThread(() -> {
                if (isDestroyed()) {
                    return;
                }
                mGroups.clear();
                mGroups.addAll(groups);
                updateRows();
            });
        });
    }

    private List<Group> loadGroups() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> infos = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN),
                PackageManager.ResolveInfoFlags.of(0));
        Map<String, Group> byPackage = new LinkedHashMap<>();
        for (ResolveInfo ri : infos) {
            ActivityInfo ai = ri.activityInfo;
            if (!ai.exported) {
                continue;
            }
            Group g = byPackage.get(ai.packageName);
            if (g == null) {
                g = new Group();
                g.appLabel = ai.applicationInfo.loadLabel(pm).toString();
                g.appIcon = ai.applicationInfo.loadIcon(pm);
                byPackage.put(ai.packageName, g);
            }
            Page p = new Page();
            p.component = new ComponentName(ai.packageName, ai.name);
            p.label = ri.loadLabel(pm).toString();
            p.className = ai.name.startsWith(ai.packageName + ".")
                    ? ai.name.substring(ai.packageName.length()) : ai.name;
            p.info = ri;
            g.pages.add(p);
        }
        Collator collator = Collator.getInstance();
        List<Group> groups = new ArrayList<>(byPackage.values());
        Collections.sort(groups, (a, b) -> collator.compare(a.appLabel, b.appLabel));
        for (Group g : groups) {
            Collections.sort(g.pages, (a, b) -> {
                int c = collator.compare(a.label, b.label);
                return c != 0 ? c : a.className.compareTo(b.className);
            });
        }
        return groups;
    }

    private void updateRows() {
        mRows.clear();
        for (Group g : mGroups) {
            boolean appMatches = matches(g.appLabel);
            List<Page> pages = new ArrayList<>();
            for (Page p : g.pages) {
                if (appMatches || matches(p.label) || matches(p.className)) {
                    pages.add(p);
                }
            }
            if (!pages.isEmpty()) {
                mRows.add(g);
                mRows.addAll(pages);
            }
        }
        mAdapter.notifyDataSetChanged();
    }

    private boolean matches(String text) {
        return mQuery.isEmpty() || text.toLowerCase(Locale.getDefault()).contains(mQuery);
    }

    private void onPageChosen(Page page) {
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        Intent launch = new Intent(Intent.ACTION_MAIN)
                .setComponent(page.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String label = TextUtils.isEmpty(page.label) ? page.className : page.label;
        ShortcutInfo shortcut = new ShortcutInfo.Builder(this,
                page.component.flattenToShortString())
                .setShortLabel(label)
                .setLongLabel(label)
                .setIcon(createIcon(sm, page.info.loadIcon(getPackageManager())))
                .setIntent(launch)
                .build();
        setResult(RESULT_OK, sm.createShortcutResultIntent(shortcut));
        finish();
    }

    /** Shortcut icons must be bitmaps: icons from other apps are drawn into one. */
    private static Icon createIcon(ShortcutManager sm, Drawable d) {
        int size = Math.max(sm.getIconMaxWidth(), sm.getIconMaxHeight());
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable aid = (AdaptiveIconDrawable) d;
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            for (Drawable layer : new Drawable[] {aid.getBackground(), aid.getForeground()}) {
                if (layer != null) {
                    layer.setBounds(0, 0, size, size);
                    layer.draw(c);
                }
            }
            return Icon.createWithAdaptiveBitmap(b);
        }
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(b));
        return Icon.createWithBitmap(b);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @Override
        public int getItemViewType(int position) {
            return mRows.get(position) instanceof Group ? TYPE_HEADER : TYPE_PAGE;
        }

        @Override
        public int getItemCount() {
            return mRows.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return type == TYPE_HEADER ? new HeaderHolder() : new PageHolder();
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object row = mRows.get(position);
            if (holder instanceof HeaderHolder) {
                Group g = (Group) row;
                HeaderHolder h = (HeaderHolder) holder;
                h.icon.setImageDrawable(g.appIcon);
                h.title.setText(g.appLabel);
                return;
            }
            Page p = (Page) row;
            PageHolder h = (PageHolder) holder;
            h.title.setText(p.label);
            h.summary.setText(p.className);
            h.itemView.setOnClickListener(v -> onPageChosen(p));

            // Rounded card per app: big outer corners, small inner corners, 2 dp gaps.
            boolean first = !(mRows.get(position - 1) instanceof Page);
            boolean last = position + 1 >= mRows.size()
                    || !(mRows.get(position + 1) instanceof Page);
            float big = dp(24);
            float small = dp(4);
            float top = first ? big : small;
            float bottom = last ? big : small;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(MaterialColors.getColor(h.itemView,
                    com.google.android.material.R.attr.colorSurfaceBright, Color.WHITE));
            bg.setCornerRadii(new float[] {top, top, top, top, bottom, bottom, bottom, bottom});
            h.card.setBackground(bg);
            ((ViewGroup.MarginLayoutParams) h.itemView.getLayoutParams()).bottomMargin =
                    last ? 0 : dp(2);
        }
    }

    private final class HeaderHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;

        HeaderHolder() {
            super(new LinearLayout(CreateShortcut.this));
            LinearLayout row = (LinearLayout) itemView;
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(30), dp(20), dp(30), dp(8));
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            icon = new ImageView(CreateShortcut.this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(24), dp(24));
            ilp.setMarginEnd(dp(12));
            row.addView(icon, ilp);
            title = new TextView(CreateShortcut.this);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            title.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
            title.setTextColor(MaterialColors.getColor(row,
                    androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY));
            row.addView(title);
        }
    }

    private final class PageHolder extends RecyclerView.ViewHolder {
        final LinearLayout card;
        final TextView title;
        final TextView summary;

        PageHolder() {
            super(new LinearLayout(CreateShortcut.this));
            card = (LinearLayout) itemView;
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(20), dp(14), dp(20), dp(14));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(16);
            lp.rightMargin = dp(16);
            card.setLayoutParams(lp);
            card.setClickable(true);
            card.setClipToOutline(true);
            card.setForeground(getDrawable(resolveAttr(android.R.attr.selectableItemBackground)));

            title = new TextView(CreateShortcut.this);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            title.setTextColor(MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
            card.addView(title);
            summary = new TextView(CreateShortcut.this);
            summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            summary.setTextColor(MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY));
            card.addView(summary);
        }
    }

    private int resolveAttr(int attr) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId;
    }
}
