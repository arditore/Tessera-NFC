/** Repository contracts and use cases. No Android: the rules about what is stored are tested on the JVM. */
plugins {
    id("tessera.jvm.library")
    id("tessera.jvm.dagger")
}

dependencies {
    api(project(":core:common"))
    api(project(":core:model"))
    api(project(":core:protocol"))
}
