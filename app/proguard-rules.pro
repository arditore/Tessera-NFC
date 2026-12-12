# Shrink and optimise, never obfuscate: a release build should stay as readable as its source,
# so anyone can check that it does what PRIVACY.md says.
-dontobfuscate

# Belt and braces: the app logs nothing about tags, and any stray log call is removed outright.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
