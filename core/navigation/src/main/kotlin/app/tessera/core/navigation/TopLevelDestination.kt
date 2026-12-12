package app.tessera.core.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import app.tessera.core.ui.icon.FieldIcons

/** The screens in the navigation bar, in order. */
enum class TopLevelDestination(val route: Any, @param:StringRes val label: Int, val icon: ImageVector) {
    Dashboard(DashboardRoute, R.string.nav_dashboard, FieldIcons.Dashboard),
    Reader(ReaderRoute, R.string.nav_reader, FieldIcons.Nfc),
    Writer(WriterRoute, R.string.nav_writer, FieldIcons.Edit),
    History(HistoryRoute, R.string.nav_history, FieldIcons.History),
    Settings(SettingsRoute, R.string.nav_settings, FieldIcons.Settings),
}
