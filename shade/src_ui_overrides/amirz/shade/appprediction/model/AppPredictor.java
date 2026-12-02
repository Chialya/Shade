package amirz.shade.appprediction.model;

/** Local callback contract used by Shade's on-device app ordering. */
public final class AppPredictor {
    private AppPredictor() { }

    public interface Callback {
        void onTargetsAvailable(java.util.List<AppTarget> targets);
    }
}
