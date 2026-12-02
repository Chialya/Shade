package amirz.shade.appprediction.model;

import android.content.pm.ShortcutInfo;
import android.os.UserHandle;

/** Minimal immutable app target; no Android prediction service is involved. */
public final class AppTarget {
    private final AppTargetId mId;
    private final String mPackageName;
    private final UserHandle mUser;
    private final String mClassName;

    private AppTarget(Builder builder) {
        mId = builder.mId;
        mPackageName = builder.mPackageName;
        mUser = builder.mUser;
        mClassName = builder.mClassName;
    }

    public String getPackageName() { return mPackageName; }
    public String getClassName() { return mClassName; }
    public UserHandle getUser() { return mUser; }

    /** Shade currently creates app targets only, not dynamic shortcut targets. */
    public ShortcutInfo getShortcutInfo() { return null; }

    public static final class Builder {
        private final AppTargetId mId;
        private final String mPackageName;
        private final UserHandle mUser;
        private String mClassName;

        public Builder(AppTargetId id, String packageName, UserHandle user) {
            if (id == null || packageName == null || user == null) {
                throw new IllegalArgumentException("Target fields must not be null");
            }
            mId = id;
            mPackageName = packageName;
            mUser = user;
        }

        public Builder setClassName(String className) {
            mClassName = className;
            return this;
        }

        public AppTarget build() {
            if (mClassName == null) {
                throw new IllegalStateException("className must be set");
            }
            return new AppTarget(this);
        }
    }
}
