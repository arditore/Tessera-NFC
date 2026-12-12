plugins {
    id("tessera.android.application")
    id("tessera.android.compose")
    id("tessera.android.hilt")
    id("tessera.kotlin.serialization")
    // No network permission, no tracking library: the build fails otherwise.
    id("tessera.android.privacy")
}

android {
    namespace = "app.tessera"
    defaultConfig {
        applicationId = "app.tessera"
        versionCode = 1
        versionName = "1.0.0"
    }
    androidResources {
        // The interface is written in English. Without this, the libraries' own translations
        // would show a few buttons in the phone's language and everything else in English.
        localeFilters += "en"
    }
}

configure<tessera.buildlogic.PrivacyExtension> {
    allowedPermissions.addAll(
        // Talking to tags. A normal permission: granted at install, nothing to ask.
        "android.permission.NFC",
        // Declared by androidx.core for itself, at signature level: it only lets this app's own
        // receivers stay unexported on Android 12 and older. No other app can hold it.
        "\${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:nfc"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:ui"))
    implementation(project(":core:navigation"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:reader"))
    implementation(project(":feature:writer"))
    implementation(project(":feature:inspector"))
    implementation(project(":feature:history"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
}
