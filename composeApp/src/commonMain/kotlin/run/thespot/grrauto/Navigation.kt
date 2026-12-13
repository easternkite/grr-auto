package run.thespot.grrauto

import androidx.compose.runtime.Composable
import org.koin.mp.KoinPlatform
import run.thespot.grrauto.feature.home.HomeRoute
import run.thespot.weft.navigation.WeftNavEntry
import run.thespot.weft.navigation.WeftNavHost

// WEFT_MISSING_COMPOSE_PREVIEW: The host requires a running Koin graph and platform back dispatcher.
@Suppress("WEFT_MISSING_COMPOSE_PREVIEW")
@Composable
fun AppNavigation() {
    // Koin starts AppKoinApplication first, so every feature entry is already registered here.
    val koin = KoinPlatform.getKoin()
    val navEntries: List<WeftNavEntry> = koin.getAll<WeftNavEntry>()
    WeftNavHost(entries = navEntries, startRoute = HomeRoute)
}
