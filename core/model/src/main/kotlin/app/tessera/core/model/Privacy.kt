package app.tessera.core.model

/**
 * What the Privacy screen shows, every line measured on the running app rather than asserted.
 *
 * Permissions come from the package manager, the dependency list from the audit the build ran
 * on this very APK, the storage figures from the files on disk.
 */
data class PrivacyReport(
    val permissions: List<DeclaredPermission>,
    val hasInternetPermission: Boolean,
    val hasNetworkStatePermission: Boolean,
    val audit: DependencyAuditInfo?,
    val storage: LocalStorageInfo,
)

data class DeclaredPermission(val name: String, val granted: Boolean)

data class DependencyAuditInfo(
    val variant: String,
    val dependencies: List<String>,
    val rulesChecked: Int,
    val violations: List<String>,
)

data class LocalStorageInfo(
    val historyEntries: Int,
    val databaseBytes: Long,
    val settingsBytes: Long,
    /** Whether the Keystore holds the history key right now (it is created on first use). */
    val encryptionKeyPresent: Boolean,
)
