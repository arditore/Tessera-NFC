import com.android.build.api.dsl.ApplicationExtension

plugins {
    id("com.android.application")
}

extensions.configure<ApplicationExtension> {
    compileSdk = TesseraBuild.COMPILE_SDK
    compileSdkMinor = TesseraBuild.COMPILE_SDK_MINOR
    buildToolsVersion = TesseraBuild.BUILD_TOOLS
    defaultConfig {
        minSdk = TesseraBuild.MIN_SDK
        targetSdk = TesseraBuild.TARGET_SDK
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    // The dependency metadata AGP embeds is encrypted with a key only Google Play can read.
    // An app that promises nothing leaves the phone has no business carrying a blob nobody else
    // can audit.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildTypes {
        getByName("release") {
            // R8 shrinks and optimises; it does not obfuscate (see proguard-rules.pro), so a
            // stack trace from a release build still reads, and the code stays auditable.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // A release is unsigned unless signed explicitly; -Ptessera.signWithDebugKey signs
            // it with the debug key so it can be installed for testing.
            if (providers.gradleProperty("tessera.signWithDebugKey").isPresent) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
    lint {
        abortOnError = true
        warningsAsErrors = true
        checkReleaseBuilds = true
        // Pinned versions are deliberate; these fire whenever anything newer ships.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

// Set on the tasks rather than through the `kotlin { }` accessor, which precompiled script
// plugins cannot always resolve on Windows.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // A warning is a bug report nobody reads: every one fails the build.
        allWarningsAsErrors.set(true)
    }
}
