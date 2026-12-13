package run.thespot.grrauto

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import run.thespot.weft.core.Weft
import run.thespot.weft.core.WeftApp

@Composable
fun App(weft: Weft, actions: run.thespot.grrauto.core.network.DeviceActions?) {
    WeftApp(weft) {
        if (actions == null) run.thespot.grrauto.feature.home.HomePreview()
        else androidx.compose.runtime.CompositionLocalProvider(run.thespot.grrauto.feature.home.LocalActions provides actions) { AppNavigation() }
    }
}

@Preview
@Composable
private fun AppPreview() {
    App(Weft(listOf(run.thespot.weft.designsystem.montage.koin.MontageDesignSystemWeftContribution())), null)
}
