package amirz.shade.appprediction.model;

/** Stable identifier for a locally generated app target. */
public final class AppTargetId {
    private final String mId;

    public AppTargetId(String id) {
        if (id == null) throw new IllegalArgumentException("id must not be null");
        mId = id;
    }

    public String getId() {
        return mId;
    }

    @Override
    public String toString() {
        return mId;
    }
}
