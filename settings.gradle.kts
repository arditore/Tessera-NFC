pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Every module resolves from the same two repositories; a module cannot quietly add a third.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Tessera"

// The application shell: navigation, activity, dependency graph, build-time privacy audit.
include(":app")

// Plain Kotlin, no Android: shared helpers, the domain model, the NFC protocol codecs and the
// use cases. Everything here is unit-tested on the JVM.
include(":core:common")
include(":core:model")
include(":core:protocol")
include(":core:domain")

// Android implementations of the domain's repositories.
include(":core:nfc")
include(":core:database")
include(":core:datastore")

// The design system and the navigation contract every feature shares.
include(":core:ui")
include(":core:navigation")

// One module per screen family.
include(":feature:dashboard")
include(":feature:reader")
include(":feature:writer")
include(":feature:inspector")
include(":feature:history")
include(":feature:settings")
