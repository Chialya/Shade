package amirz.shade.appprediction.model;

/** Local launch event retained for Shade's tracker message flow. */
public final class AppTargetEvent {
    public static final int ACTION_LAUNCH = 1;

    private final AppTarget mTarget;
    private final int mAction;
    private final String mLaunchLocation;

    private AppTargetEvent(Builder builder) {
        mTarget = builder.mTarget;
        mAction = builder.mAction;
        mLaunchLocation = builder.mLaunchLocation;
    }

    public AppTarget getTarget() { return mTarget; }
    public int getAction() { return mAction; }
    public String getLaunchLocation() { return mLaunchLocation; }

    public static final class Builder {
        private final AppTarget mTarget;
        private final int mAction;
        private String mLaunchLocation;

        public Builder(AppTarget target, int action) {
            if (target == null) throw new IllegalArgumentException("target must not be null");
            mTarget = target;
            mAction = action;
        }

        public Builder setLaunchLocation(String launchLocation) {
            mLaunchLocation = launchLocation;
            return this;
        }

        public AppTargetEvent build() {
            return new AppTargetEvent(this);
        }
    }
}
