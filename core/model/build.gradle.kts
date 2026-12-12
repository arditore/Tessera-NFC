plugins {
    id("tessera.jvm.library")
    id("tessera.kotlin.serialization")
}

dependencies {
    api(project(":core:common"))
    api(libs.kotlinx.serialization.json)
}
