/** The routes between screens, typed and serializable, so features navigate without knowing each other. */
plugins {
    id("tessera.android.library")
    id("tessera.android.compose")
    id("tessera.kotlin.serialization")
}

android {
    namespace = "app.tessera.core.navigation"
}

dependencies {
    implementation(project(":core:ui"))
    api(libs.androidx.navigation.compose)
}
