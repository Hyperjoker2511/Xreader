package app.xreader.data.reader

/**
 * A3 size diet (Dec 7 update, owner Q3 + Goldfish C-10): the state of
 * the eye-tracking model pack.
 *
 * The face-detection model is no longer bundled in the APK. The app
 * ships only the thin Play Services client
 * (`play-services-mlkit-face-detection`); Google Play services
 * downloads the model the first time a user turns eye tracking on,
 * and [MlKitEyeTracker] drives that download through the
 * ModuleInstall API, mirroring its progress into this holder.
 *
 * The UI (reader sheet / Labs) reads [MlKitEyeTracker.modelState] and
 * words each state plainly — the feature must never silently spin:
 * a device without Google Play services, or a first use with no
 * connection, gets words, not a spinner forever.
 */
enum class EyeModelState {
    /** Nobody has asked for the model yet in this process, or the
     * tracker has not finished its first availability check. The UI
     * treats this like NOT_DOWNLOADED until a check lands. */
    UNKNOWN,

    /** The model pack is not on the device; turning eye tracking on
     * will ask Play services to download it (one time). */
    NOT_DOWNLOADED,

    /** Play services is downloading/installing the pack now. */
    DOWNLOADING,

    /** The pack is on the device; eye tracking can start. */
    READY,

    /** This device has no working Google Play services, so the pack
     * can never arrive. Permanent for this device — the UI must say
     * so in plain words and not offer a retry that cannot work. */
    UNAVAILABLE_NO_GMS
}
