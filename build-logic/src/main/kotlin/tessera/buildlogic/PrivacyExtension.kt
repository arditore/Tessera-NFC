package tessera.buildlogic

import org.gradle.api.provider.SetProperty

/** Configured in app/build.gradle.kts under `privacy { }`. */
interface PrivacyExtension {
    /**
     * Every permission the app may hold; anything else in the merged manifest fails the build.
     * `${applicationId}` is replaced with the variant's application ID.
     */
    val allowedPermissions: SetProperty<String>
}
