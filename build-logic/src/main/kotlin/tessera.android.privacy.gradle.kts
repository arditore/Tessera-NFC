import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import tessera.buildlogic.DependencyAudit
import tessera.buildlogic.PrivacyExtension
import tessera.buildlogic.VerifyManifestPermissions

/**
 * The privacy guarantees, written down as build failures. Applied to the app, after
 * `tessera.android.application`.
 *
 * For every variant, debug included (a debug build that quietly gained a permission is how a
 * release gains it a week later):
 *
 * - `verify<Variant>ManifestPermissions`: the merged manifest holds only allowlisted permissions.
 * - `audit<Variant>Dependencies`: no tracking, proprietary or network library on the runtime
 *   classpath; the audited list and PRIVACY.md are packaged as assets for the Privacy screen.
 *
 * Both run before `assemble<Variant>` and `check`, so a build that breaks a promise never produces
 * an APK. `./gradlew :app:privacyAudit` runs them all.
 */
val privacy = extensions.create<PrivacyExtension>("privacy")
val privacyAudit = tasks.register("privacyAudit") {
    group = "verification"
    description = "Runs every manifest-permission and dependency audit."
}

extensions.configure<ApplicationAndroidComponentsExtension> {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }

        val permissions = tasks.register<VerifyManifestPermissions>("verify${name}ManifestPermissions") {
            group = "verification"
            description = "Fails if the $name merged manifest asks for a permission off the allowlist."
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            allowedPermissions.set(
                variant.applicationId.zip(privacy.allowedPermissions) { id, allowed ->
                    allowed.map { it.replace("\${applicationId}", id) }.toSet()
                },
            )
        }

        val audit = tasks.register<DependencyAudit>("audit${name}Dependencies") {
            group = "verification"
            description = "Fails on tracking or network libraries in $name and packages the audit."
            variantName.set(variant.name)
            rootComponent.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
            privacyPolicy.set(rootProject.layout.projectDirectory.file("PRIVACY.md"))
        }
        // The audit's output directory becomes an asset source of the variant: the assets cannot be
        // merged, and so the APK cannot be built, without the audit having passed.
        variant.sources.assets?.addGeneratedSourceDirectory(audit, DependencyAudit::outputDirectory)

        privacyAudit.configure { dependsOn(permissions, audit) }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(permissions, audit) }
        tasks.matching { it.name == "assemble$name" || it.name == "bundle$name" }
            .configureEach { dependsOn(permissions) }
    }
}
