package app.tessera.core.model

enum class ThemeMode { System, Light, Dark }

/** Accent families for when the wallpaper's colours are not wanted (or not available, before Android 12). */
enum class AccentPalette(val hue: Float, val chroma: Float) {
    /** The app's own colour, the violet of its icon. */
    Iris(hue = 258f, chroma = 0.8f),
    Lagoon(hue = 186f, chroma = 1f),
    Moss(hue = 130f, chroma = 0.85f),
    Dusk(hue = 300f, chroma = 0.9f),
    Slate(hue = 218f, chroma = 0.45f),
    Ember(hue = 22f, chroma = 0.95f),
}

/** How long history entries are kept before they delete themselves. 0 means until deleted by hand. */
enum class Retention(val days: Int) {
    OneDay(1),
    OneWeek(7),
    OneMonth(30),
    ThreeMonths(90),
    Forever(0),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val palette: AccentPalette = AccentPalette.Iris,
    val blackTheme: Boolean = false,

    /** Keep a history of scans at all. Only metadata unless the two switches below are on. */
    val historyEnabled: Boolean = true,
    /** Keep tag identifiers in the history (encrypted). Off: an identifier can track a person. */
    val storeIdentifiers: Boolean = false,
    /** Keep tag contents in the history (encrypted). Off: a tag can carry a password or an address. */
    val storeContents: Boolean = false,
    val retention: Retention = Retention.OneMonth,
    /**
     * Private scanning: nothing is kept, whatever the history settings say, and the last scan is
     * forgotten as soon as the app leaves the screen.
     */
    val privateMode: Boolean = false,

    /** Show identifiers as dots until tapped, for screens other people can see. */
    val maskIdentifiers: Boolean = false,
    /** Blocks screenshots and hides the app in the recent-apps preview. */
    val secureScreen: Boolean = false,
    val haptics: Boolean = true,
    /** The system's own sound when a tag is detected. */
    val systemSounds: Boolean = true,
    /** Read page and block memory where the technology allows it without a key. */
    val readMemory: Boolean = true,
)
