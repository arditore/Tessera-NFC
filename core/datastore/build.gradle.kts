/** The app's settings, in DataStore, in the app's private storage. */
plugins {
    id("tessera.android.library")
    id("tessera.android.hilt")
}

android {
    namespace = "app.tessera.core.datastore"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
}
