/** The SDK levels every module is built against, in one place. */
object TesseraBuild {
    /**
     * Android 17, minor release 2: the newest stable platform. The current Compose libraries need
     * at least 37.1 to compile against; the minor level adds APIs and changes no behaviour.
     */
    const val COMPILE_SDK = 37
    const val COMPILE_SDK_MINOR = 2
    const val TARGET_SDK = 37

    /**
     * Android 8.0. Reader mode, ISO-DEP and the Keystore's AES-GCM are all older than this; what
     * is newer (Material You colours on 12, secure NFC on 10, observe mode on 15) is checked for
     * at run time and degrades to an honest "not available".
     */
    const val MIN_SDK = 26

    const val BUILD_TOOLS = "37.0.0"
}
