/** The NFC engine: reader mode, tag reading, NDEF writing, ISO-DEP exchanges, device capabilities. */
plugins {
    id("tessera.android.library")
    id("tessera.android.hilt")
}

android {
    namespace = "app.tessera.core.nfc"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
