package app.tessera.core.navigation

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Serializable
data object DashboardRoute

@Serializable
data object ReaderRoute

@Serializable
data object WriterRoute

/** The inspector, on the tag read last ([historyId] -1) or on a history entry's stored snapshot. */
@Serializable
data class InspectorRoute(val historyId: Long = LIVE)

const val LIVE = -1L

@Serializable
data object HistoryRoute

@Serializable
data class HistoryDetailRoute(val id: Long)

@Serializable
data object SettingsRoute

/** One page of the settings. */
@Serializable
data class SettingsPageRoute(val page: SettingsPage)

/** Kept whole in release builds: navigation finds its serializer by reflection. */
@Keep
@Serializable
enum class SettingsPage { Appearance, Scanning, History, Privacy, PrivacyPolicy, Dependencies, About }
