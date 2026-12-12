/**
 * A screen family: Compose UI, a Hilt view model, and the shared design system, domain and
 * navigation contract. A feature never depends on another feature, nor on the Android
 * implementations in core:nfc, core:database or core:datastore: it sees the domain's interfaces.
 */
plugins {
    id("tessera.android.library")
    id("tessera.android.compose")
    id("tessera.android.hilt")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    add("implementation", project(":core:common"))
    add("implementation", project(":core:model"))
    add("implementation", project(":core:domain"))
    add("implementation", project(":core:ui"))
    add("implementation", project(":core:navigation"))
    add("implementation", libs.findLibrary("androidx-hilt-lifecycle-viewmodel-compose").get())
    add("implementation", libs.findLibrary("androidx-lifecycle-runtime-compose").get())
    add("implementation", libs.findLibrary("androidx-lifecycle-viewmodel-compose").get())
    add("implementation", libs.findLibrary("androidx-navigation-compose").get())
    add("implementation", libs.findLibrary("kotlinx-coroutines-android").get())
}
