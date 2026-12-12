package tessera.buildlogic

import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element

/**
 * Fails the build when the merged manifest asks for any permission that is not on the allowlist.
 *
 * An allowlist rather than a list of forbidden permissions: the question is never "is this one
 * dangerous" but "does the app need it", and the answer for everything but NFC is no. The merged
 * manifest is the one the APK ships with, after every library's manifest has been folded in, so a
 * dependency that quietly brings `INTERNET` or a location permission stops the build here instead
 * of being found later in an APK.
 */
abstract class VerifyManifestPermissions : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    /** Permission names the app may hold. `${applicationId}` is already resolved. */
    @get:Input
    abstract val allowedPermissions: SetProperty<String>

    @TaskAction
    fun verify() {
        val document = DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(mergedManifest.get().asFile)
        val requested = PERMISSION_TAGS.flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).mapNotNull { index ->
                (nodes.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name")?.takeIf { it.isNotBlank() }
            }
        }.toSortedSet()
        val unexpected = requested - allowedPermissions.get()
        if (unexpected.isNotEmpty()) {
            throw GradleException(
                "The merged manifest asks for permissions this app does not need:\n" +
                    unexpected.joinToString("\n") { "  - $it" } +
                    "\nFind the library that added it (build/intermediates/manifest_merge_blame_file), " +
                    "then remove the library, or remove the permission with tools:node=\"remove\" " +
                    "if the library truly works without it. Update PRIVACY.md if the allowlist changes.",
            )
        }
        logger.lifecycle("Manifest permissions: ${requested.joinToString().ifEmpty { "none" }}")
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val PERMISSION_TAGS = listOf("uses-permission", "uses-permission-sdk-23")
    }
}
