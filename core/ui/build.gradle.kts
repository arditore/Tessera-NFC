/** The design system: theme, palettes, type, shapes, motion, icons and the shared components. */
plugins {
    id("tessera.android.library")
    id("tessera.android.compose")
}

android {
    namespace = "app.tessera.core.ui"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.graphics.shapes)
    implementation(libs.androidx.core.ktx)
}
