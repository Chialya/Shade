/*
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

package com.android.launcher3.settings;

import static androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS;

import static com.android.launcher3.SessionCommitReceiver.ADD_ICON_PREFERENCE_KEY;
import static com.android.launcher3.states.RotationHelper.ALLOW_ROTATION_PREFERENCE_KEY;
import static com.android.launcher3.states.RotationHelper.getAllowRotationDefaultValue;
import static com.android.launcher3.util.SecureSettingsObserver.newNotificationSettingsObserver;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowInsets;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import android.graphics.Typeface;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.appcompat.widget.Toolbar;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartFragmentCallback;
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartScreenCallback;
import androidx.preference.PreferenceGroup.PreferencePositionCallback;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.LauncherFiles;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.transition.MaterialSharedAxis;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.config.FeatureFlags;
import com.android.launcher3.graphics.GridOptionsProvider;
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper;
import com.android.launcher3.util.SecureSettingsObserver;

/**
 * Settings activity for Launcher. Currently implements the following setting: Allow rotation
 */
public class SettingsActivity extends AppCompatActivity
        implements OnPreferenceStartFragmentCallback, OnPreferenceStartScreenCallback,
        SharedPreferences.OnSharedPreferenceChangeListener{

    private static final String DEVELOPER_OPTIONS_KEY = "pref_developer_options";
    private static final String FLAGS_PREFERENCE_KEY = "flag_toggler";

    private static final String NOTIFICATION_DOTS_PREFERENCE_KEY = "pref_icon_badging";
    /** Hidden field Settings.Secure.ENABLED_NOTIFICATION_LISTENERS */
    private static final String NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners";

    public static final String EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key";
    public static final String EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args";
    private static final int DELAY_HIGHLIGHT_DURATION_MILLIS = 600;
    public static final String SAVE_HIGHLIGHTED_KEY = "android:preference_highlighted";

    public static final String GRID_OPTIONS_PREFERENCE_KEY = "pref_grid_options";

    /** Round background behind the back arrow, always visible like in the Android settings. */
    protected void styleBackButton() {
        Toolbar toolbar = findViewById(R.id.settings_toolbar);
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof ImageButton && ((ImageButton) child).getDrawable() != null
                    && ((ImageButton) child).getDrawable() == toolbar.getNavigationIcon()) {
                child.setBackgroundResource(R.drawable.settings_back_background);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Draw behind the system bars with icon colours matching light/dark mode.
        EdgeToEdge.enable(this);
        setContentView(R.layout.settings_activity);
        setSupportActionBar(findViewById(R.id.settings_toolbar));

        // Edge-to-edge: the app bar extends under the status bar, the list stays clear of the
        // navigation bar.
        View root = findViewById(R.id.settings_root);
        AppBarLayout appBar = findViewById(R.id.settings_app_bar);
        if (savedInstanceState == null) {
            // Like the system settings: open with the large title already collapsed into the
            // top bar; scrolling down reveals it again.
            appBar.setExpanded(false, false);
        }
        View container = findViewById(R.id.settings_container);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, 0, bars.right, 0);
            appBar.setPadding(0, bars.top, 0, 0);
            container.setPadding(0, 0, 0, bars.bottom);
            return WindowInsets.CONSUMED;
        });

        FragmentManager fm = getSupportFragmentManager();
        fm.addOnBackStackChangedListener(() -> {
            int count = fm.getBackStackEntryCount();
            CharSequence title =
                    count == 0 ? getDefaultTitle() : fm.getBackStackEntryAt(count - 1).getName();
            setTitle(title);
            // The large header keeps its first title unless it is set explicitly.
            CollapsingToolbarLayout header = findViewById(R.id.settings_collapsing_toolbar);
            if (header != null) {
                header.setTitle(title);
            }
        });

        if (savedInstanceState == null) {
            Bundle args = new Bundle();
            String prefKey = getIntent().getStringExtra(EXTRA_FRAGMENT_ARG_KEY);
            if (!TextUtils.isEmpty(prefKey)) {
                args.putString(EXTRA_FRAGMENT_ARG_KEY, prefKey);
            }

            Fragment f = instantiateFragment(getString(R.string.settings_fragment_name), args);
            // Display the fragment as the main content.
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.settings_container, f)
                    .commit();
        }
        Utilities.getPrefs(getApplicationContext()).registerOnSharedPreferenceChangeListener(this);
    }
    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (GRID_OPTIONS_PREFERENCE_KEY.equals(key)) {

            final ComponentName cn = new ComponentName(getApplicationContext(),
                    GridOptionsProvider.class);
            Context c = getApplicationContext();
            int oldValue = c.getPackageManager().getComponentEnabledSetting(cn);
            int newValue;
            if (Utilities.getPrefs(c).getBoolean(GRID_OPTIONS_PREFERENCE_KEY, false)) {
                newValue = PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            } else {
                newValue = PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            }

            if (oldValue != newValue) {
                c.getPackageManager().setComponentEnabledSetting(cn, newValue,
                        PackageManager.DONT_KILL_APP);
            }
        }
    }

    private CharSequence getDefaultTitle() {
        try {
            return getPackageManager().getActivityInfo(getComponentName(), 0)
                    .loadLabel(getPackageManager());
        } catch (PackageManager.NameNotFoundException e) {
            return getTitle();
        }
    }

    private Fragment instantiateFragment(String className, Bundle args) {
        Fragment f = getSupportFragmentManager().getFragmentFactory()
                .instantiate(getClassLoader(), className);
        f.setArguments(args);
        return f;
    }

    public boolean startFragment(String fragment, Bundle args, CharSequence title) {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) {
            // Sometimes onClick can come after onPause because of being posted on the handler.
            // Skip starting new fragments in that case.
            return false;
        }
        Fragment f = instantiateFragment(fragment, args);
        if (f instanceof DialogFragment) {
            ((DialogFragment) f).show(fm, null);
        } else {
            // Material shared-axis motion like the system settings: the new page slides in from
            // the side, the old one moves out; reversed when going back.
            Fragment current = fm.findFragmentById(R.id.settings_container);
            if (current != null) {
                current.setExitTransition(new MaterialSharedAxis(MaterialSharedAxis.X, true));
                current.setReenterTransition(new MaterialSharedAxis(MaterialSharedAxis.X, false));
            }
            f.setEnterTransition(new MaterialSharedAxis(MaterialSharedAxis.X, true));
            f.setReturnTransition(new MaterialSharedAxis(MaterialSharedAxis.X, false));
            fm
                    .beginTransaction()
                    .setReorderingAllowed(true)
                    .replace(R.id.settings_container, f)
                    .addToBackStack(title == null ? null : title.toString())
                    .commit();
        }
        return true;
    }

    @Override
    public boolean onPreferenceStartFragment(
            @NonNull PreferenceFragmentCompat caller, @NonNull Preference pref) {
        return startFragment(pref.getFragment(), pref.getExtras(), pref.getTitle());
    }

    @Override
    public boolean onPreferenceStartScreen(
            @NonNull PreferenceFragmentCompat caller, @NonNull PreferenceScreen pref) {
        Bundle args = new Bundle();
        args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.getKey());
        return startFragment(getString(R.string.settings_fragment_name), args, pref.getTitle());
    }

    /**
     * This fragment shows the launcher preferences.
     */
    public static class LauncherSettingsFragment extends PreferenceFragmentCompat {

        private SecureSettingsObserver mNotificationDotsObserver;

        private String mHighLightKey;
        private boolean mPreferenceHighlighted = false;
        private SettingsCardDecoration mCardDecoration;

        @NonNull
        @Override
        protected RecyclerView.Adapter onCreateAdapter(@NonNull PreferenceScreen screen) {
            // Card background with a press ripple per entry, set whenever an entry is bound.
            return new PreferenceGroupAdapter(screen) {
                @Override
                public void onBindViewHolder(@NonNull PreferenceViewHolder holder, int position) {
                    super.onBindViewHolder(holder, position);
                    if (mCardDecoration != null) {
                        mCardDecoration.applyCardBackground(this, holder.itemView, position);
                    }
                }
            };
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            final Bundle args = getArguments();
            mHighLightKey = args == null ? null : args.getString(EXTRA_FRAGMENT_ARG_KEY);
            if (rootKey == null && !TextUtils.isEmpty(mHighLightKey)) {
                rootKey = getParentKeyForPref(mHighLightKey);
            }

            if (savedInstanceState != null) {
                mPreferenceHighlighted = savedInstanceState.getBoolean(SAVE_HIGHLIGHTED_KEY);
            }

            getPreferenceManager().setSharedPreferencesName(LauncherFiles.SHARED_PREFERENCES_KEY);
            setPreferencesFromResource(R.xml.launcher_preferences, rootKey);

            PreferenceScreen screen = getPreferenceScreen();
            for (int i = screen.getPreferenceCount() - 1; i >= 0; i--) {
                Preference preference = screen.getPreference(i);
                if (preference instanceof PreferenceCategory) {
                    PreferenceCategory category = (PreferenceCategory) preference;
                    for (int j = 0; j < category.getPreferenceCount(); j++) {
                        Preference nestedPref = category.getPreference(j);
                        if (!initPreference(nestedPref)) {
                            category.removePreference(nestedPref);
                        }
                    }
                } else if (!initPreference(preference)) {
                    screen.removePreference(preference);
                }
            }
            removeIconSpace(screen);
        }

        /** Settings have no icons: align text to the card edge like the system settings. */
        private static void removeIconSpace(PreferenceGroup group) {
            group.setIconSpaceReserved(false);
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceGroup) {
                    removeIconSpace((PreferenceGroup) p);
                } else {
                    p.setIconSpaceReserved(false);
                    // Long titles wrap instead of being cut off, like the system settings.
                    p.setSingleLineTitle(false);
                }
            }
        }

        @Override
        public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            // Material 3 grouping: no divider lines, each category's entries on a rounded card.
            setDivider(null);
            mCardDecoration = new SettingsCardDecoration(view.getContext());
            getListView().addItemDecoration(mCardDecoration);
            // Entry titles medium weight like the system settings. Set on the view directly:
            // the theme's text appearance did not reach the preference titles (#185).
            RecyclerView list = getListView();
            list.addOnChildAttachStateChangeListener(
                    new RecyclerView.OnChildAttachStateChangeListener() {
                        @Override
                        public void onChildViewAttachedToWindow(@NonNull View child) {
                            int pos = list.getChildAdapterPosition(child);
                            if (pos == RecyclerView.NO_POSITION
                                    || !(list.getAdapter() instanceof PreferenceGroupAdapter)) {
                                return;
                            }
                            Preference p = ((PreferenceGroupAdapter) list.getAdapter())
                                    .getItem(pos);
                            TextView title = child.findViewById(android.R.id.title);
                            if (title != null && !(p instanceof PreferenceCategory)) {
                                title.setTypeface(Typeface.create(title.getTypeface(), 500,
                                        false));
                            }
                        }

                        @Override
                        public void onChildViewDetachedFromWindow(@NonNull View child) {
                        }
                    });
        }

        @Override
        public void onSaveInstanceState(@NonNull Bundle outState) {
            super.onSaveInstanceState(outState);
            outState.putBoolean(SAVE_HIGHLIGHTED_KEY, mPreferenceHighlighted);
        }

        /**
         * Only the gear is active: it opens the preference's fragment (sub page) with the
         * preference title in the header. A tap on the row does nothing.
         */
        protected void initGearPreference(GearPreference pref) {
            pref.setSelectable(false);
            pref.setOnGearClickListener(v -> {
                if (getActivity() instanceof SettingsActivity) {
                    ((SettingsActivity) getActivity()).onPreferenceStartFragment(this, pref);
                }
            });
        }

        protected String getParentKeyForPref(String key) {
            return null;
        }

        /**
         * Initializes a preference. This is called for every preference. Returning false here
         * will remove that preference from the list.
         */
        protected boolean initPreference(Preference preference) {
            switch (preference.getKey()) {
                case NOTIFICATION_DOTS_PREFERENCE_KEY:
                    if (!getResources().getBoolean(R.bool.notification_dots_enabled)) {
                        return false;
                    }

                    // Listen to system notification dot settings while this UI is active.
                    mNotificationDotsObserver = newNotificationSettingsObserver(
                            getActivity(), (NotificationDotsPreference) preference);
                    mNotificationDotsObserver.register();
                    // Also listen if notification permission changes
                    mNotificationDotsObserver.getResolver().registerContentObserver(
                            Settings.Secure.getUriFor(NOTIFICATION_ENABLED_LISTENERS), false,
                            mNotificationDotsObserver);
                    mNotificationDotsObserver.dispatchOnChange();
                    initGearPreference((GearPreference) preference);
                    return true;

                case ADD_ICON_PREFERENCE_KEY:
                    return true;

                case ALLOW_ROTATION_PREFERENCE_KEY:
                    if (getResources().getBoolean(R.bool.allow_rotation)) {
                        // Launcher supports rotation by default. No need to show this setting.
                        return false;
                    }
                    // Initialize the UI once
                    preference.setDefaultValue(getAllowRotationDefaultValue());
                    return true;

                case FLAGS_PREFERENCE_KEY:
                    // Only show flag toggler UI if this build variant implements that.
                    return FeatureFlags.showFlagTogglerUi(getContext());

                case DEVELOPER_OPTIONS_KEY:
                    // Show if plugins are enabled or flag UI is enabled.
                    return FeatureFlags.showFlagTogglerUi(getContext()) ||
                            PluginManagerWrapper.hasPlugins(getContext());
                case GRID_OPTIONS_PREFERENCE_KEY:
                    return Utilities.isDevelopersOptionsEnabled(getContext()) &&
                            Utilities.IS_DEBUG_DEVICE &&
                            Utilities.existsStyleWallpapers(getContext());
            }

            return true;
        }

        @Override
        public void onResume() {
            super.onResume();
            // Access may have been granted or revoked in the system settings meanwhile.
            if (mNotificationDotsObserver != null) {
                mNotificationDotsObserver.dispatchOnChange();
            }

            if (isAdded() && !mPreferenceHighlighted) {
                PreferenceHighlighter highlighter = createHighlighter();
                if (highlighter != null) {
                    getView().postDelayed(highlighter, DELAY_HIGHLIGHT_DURATION_MILLIS);
                    mPreferenceHighlighted = true;
                } else {
                    requestAccessibilityFocus(getListView());
                }
            }
        }

        private PreferenceHighlighter createHighlighter() {
            if (TextUtils.isEmpty(mHighLightKey)) {
                return null;
            }

            PreferenceScreen screen = getPreferenceScreen();
            if (screen == null) {
                return null;
            }

            RecyclerView list = getListView();
            PreferencePositionCallback callback = (PreferencePositionCallback) list.getAdapter();
            int position = callback.getPreferenceAdapterPosition(mHighLightKey);
            return position >= 0 ? new PreferenceHighlighter(list, position) : null;
        }

        private void requestAccessibilityFocus(@NonNull final RecyclerView rv) {
            rv.post(() -> {
                if (!rv.hasFocus() && rv.getChildCount() > 0) {
                    rv.getChildAt(0)
                            .performAccessibilityAction(ACTION_ACCESSIBILITY_FOCUS, null);
                }
            });
        }

        @Override
        public void onDestroy() {
            if (mNotificationDotsObserver != null) {
                mNotificationDotsObserver.unregister();
                mNotificationDotsObserver = null;
            }
            super.onDestroy();
        }
    }
}
