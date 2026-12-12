/** The NFC Forum and ISO formats, in plain Kotlin: NDEF, RTDs, APDUs, Type 2 / ISO 15693 layouts. */
plugins {
    id("tessera.jvm.library")
}

dependencies {
    api(project(":core:common"))
    api(project(":core:model"))
}
