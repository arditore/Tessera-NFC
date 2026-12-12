package tessera.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Audits every library that reaches the app's runtime classpath, transitive ones included, and
 * writes the result into the APK's assets.
 *
 * Two things come out of it:
 *
 * - **A failed build** when any artifact belongs to a known analytics, advertising,
 *   crash-reporting or attribution SDK, to Google Play services or Firebase, or to an HTTP client
 *   library. Coordinates are checked, not file names: AARs are transformed before they reach a
 *   classpath and their paths no longer carry the group.
 * - **`privacy/dependency-audit.json`**, the full list of what was audited. The Privacy screen
 *   reads it, so the "no tracking SDK" line it shows is the outcome of this check on the very
 *   build that is installed, not a sentence typed into a string resource.
 *
 * This is a tripwire for the known offenders, not a proof: the dependency list in DEPENDENCIES.md
 * and a reader of the code remain the authority.
 */
abstract class DependencyAudit : DefaultTask() {

    @get:Input
    abstract val variantName: Property<String>

    /** Wired from `runtimeConfiguration.incoming.resolutionResult.rootComponent`. */
    @get:Input
    abstract val rootComponent: Property<ResolvedComponentResult>

    /** PRIVACY.md at the repository root, shipped beside the audit so the app can show it. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val privacyPolicy: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun audit() {
        val modules = resolvedModules(rootComponent.get())
            .map { "${it.group}:${it.module}:${it.version}" }
            .sorted()
        val violations = modules.filter { coordinate ->
            val group = coordinate.substringBefore(':')
            FORBIDDEN_GROUPS.any { group == it || group.startsWith("$it.") }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Tracking, analytics, proprietary or network libraries on the ${variantName.get()} " +
                    "runtime classpath:\n" + violations.joinToString("\n") { "  - $it" },
            )
        }

        val dir = outputDirectory.get().asFile.resolve("privacy")
        dir.mkdirs()
        dir.resolve("dependency-audit.json").writeText(json(modules))
        privacyPolicy.get().asFile.copyTo(dir.resolve("PRIVACY.md"), overwrite = true)
        logger.lifecycle("Dependency audit (${variantName.get()}): ${modules.size} libraries, no violations.")
    }

    private fun json(modules: List<String>): String = buildString {
        append("{\n")
        append("  \"variant\": \"").append(variantName.get()).append("\",\n")
        append("  \"rulesChecked\": ").append(FORBIDDEN_GROUPS.size).append(",\n")
        append("  \"violations\": [],\n")
        append("  \"dependencies\": [\n")
        modules.forEachIndexed { i, m ->
            // Maven coordinates cannot contain quotes or backslashes, so no escaping is needed.
            append("    \"").append(m).append('"')
            if (i < modules.lastIndex) append(',')
            append('\n')
        }
        append("  ]\n}\n")
    }

    private fun resolvedModules(root: ResolvedComponentResult): Set<ModuleComponentIdentifier> {
        val seen = mutableSetOf<ResolvedComponentResult>()
        val modules = mutableSetOf<ModuleComponentIdentifier>()
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            if (!seen.add(component)) continue
            (component.id as? ModuleComponentIdentifier)?.let(modules::add)
            component.dependencies
                .filterIsInstance<ResolvedDependencyResult>()
                .forEach { queue.addLast(it.selected) }
        }
        return modules
    }

    companion object {
        /**
         * Maven groups that may never reach the app. Grouped by why; a group's sub-groups are
         * covered too (`com.google.firebase` also catches `com.google.firebase.crashlytics`).
         */
        val FORBIDDEN_GROUPS: List<String> = listOf(
            // Google Play services, Firebase and their telemetry transport.
            "com.google.android.gms", "com.google.firebase", "com.google.android.play",
            "com.google.android.datatransport", "com.google.android.ads", "com.google.ads",
            "com.google.mlkit", "com.google.android.libraries.places",
            // Crash reporting and performance monitoring services.
            "com.crashlytics", "io.fabric", "io.sentry", "com.bugsnag", "com.instabug",
            "com.newrelic", "com.datadoghq", "io.embrace", "com.microsoft.appcenter",
            "com.raygun", "ch.acra",
            // Product analytics, attribution and session recording.
            "com.mixpanel", "com.amplitude", "com.segment", "com.flurry", "com.appsflyer",
            "com.adjust", "io.branch", "com.kochava", "com.heapanalytics", "com.posthog",
            "com.smartlook", "com.uxcam", "com.yandex", "com.clevertap", "com.braze",
            "com.appboy", "com.onesignal", "com.facebook", "com.huawei.hms", "com.umeng",
            "com.tencent.bugly", "com.countly", "org.matomo",
            // Advertising networks.
            "com.applovin", "com.unity3d.ads", "com.ironsource", "com.chartboost", "com.vungle",
            "com.mopub", "com.startapp", "com.inmobi", "com.adcolony", "com.bytedance",
            // HTTP clients: no feature of this app talks to a server, so none belongs here.
            "com.squareup.okhttp", "com.squareup.okhttp3", "com.squareup.retrofit2",
            "io.ktor", "com.android.volley", "org.apache.httpcomponents", "io.grpc",
            "org.java-websocket", "com.koushikdutta",
        )
    }
}
