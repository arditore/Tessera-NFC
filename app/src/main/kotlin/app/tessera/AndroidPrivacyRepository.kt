package app.tessera

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import app.tessera.core.common.IoDispatcher
import app.tessera.core.datastore.DataStoreSettingsRepository
import app.tessera.core.domain.repository.HistoryRepository
import app.tessera.core.domain.repository.PrivacyRepository
import app.tessera.core.model.DeclaredPermission
import app.tessera.core.model.DependencyAuditInfo
import app.tessera.core.model.LocalStorageInfo
import app.tessera.core.model.PrivacyReport
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Builds the Privacy screen from facts about this installed APK: the permissions the package
 * manager says it holds, the dependency audit the build wrote into its assets, and the sizes of
 * the files it keeps. Nothing here is a constant that could drift from the truth.
 */
class AndroidPrivacyRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val history: HistoryRepository,
    private val settingsStore: DataStoreSettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : PrivacyRepository {

    @Serializable
    private data class AuditFile(
        val variant: String,
        val rulesChecked: Int,
        val violations: List<String>,
        val dependencies: List<String>,
    )

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun report(): PrivacyReport = withContext(io) {
        val info = packageInfo()
        val requested = info.requestedPermissions.orEmpty()
        val flags = info.requestedPermissionsFlags ?: IntArray(0)
        val permissions = requested.mapIndexed { i, name ->
            DeclaredPermission(name, granted = flags.getOrNull(i)?.let { it and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 } == true)
        }
        val storage = history.storageInfo()
        PrivacyReport(
            permissions = permissions,
            hasInternetPermission = INTERNET in requested,
            hasNetworkStatePermission = NETWORK_STATE in requested,
            audit = audit(),
            storage = LocalStorageInfo(
                historyEntries = storage.entries,
                databaseBytes = storage.databaseBytes,
                settingsBytes = settingsStore.file.takeIf { it.exists() }?.length() ?: 0,
                encryptionKeyPresent = storage.keyPresent,
            ),
        )
    }

    override suspend fun policyText(): String? = withContext(io) { asset("privacy/PRIVACY.md") }

    private fun audit(): DependencyAuditInfo? {
        val text = asset("privacy/dependency-audit.json") ?: return null
        return try {
            val file = json.decodeFromString(AuditFile.serializer(), text)
            DependencyAuditInfo(file.variant, file.dependencies, file.rulesChecked, file.violations)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun asset(path: String): String? = try {
        context.assets.open(path).use { it.readBytes().decodeToString() }
    } catch (_: IOException) {
        null
    }

    private fun packageInfo(): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION") // The only form before Android 13.
            pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
    }

    private companion object {
        const val INTERNET = "android.permission.INTERNET"
        const val NETWORK_STATE = "android.permission.ACCESS_NETWORK_STATE"
    }
}
