/** kotlinx.serialization: snapshots kept in the encrypted history, drafts saved across process death. */
plugins {
    id("org.jetbrains.kotlin.plugin.serialization")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    add("implementation", libs.findLibrary("kotlinx-serialization-json").get())
}
