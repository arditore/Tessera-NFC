/**
 * Dagger code generation for a plain Kotlin module: its `@Inject` constructors get their factories
 * generated here, so Hilt in the app can build the use cases without the module knowing Android.
 */
plugins {
    id("com.google.devtools.ksp")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    add("implementation", libs.findLibrary("dagger").get())
    add("ksp", libs.findLibrary("dagger-compiler").get())
}
