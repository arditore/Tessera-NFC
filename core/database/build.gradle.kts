/** Scan history: Room, with identifiers and tag contents sealed by a key in the Android Keystore. */
plugins {
    id("tessera.android.library")
    id("tessera.android.hilt")
    id("tessera.kotlin.serialization")
}

android {
    namespace = "app.tessera.core.database"
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
}
