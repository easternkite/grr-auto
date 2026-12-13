package run.thespot.grrauto

import org.koin.core.annotation.*
import org.koin.plugin.module.dsl.startKoin
import run.thespot.grrauto.feature.home.HomeModule
import run.thespot.weft.core.*
import run.thespot.weft.core.designsystem.WeftDesignSystem
import run.thespot.weft.designsystem.montage.koin.MontageDesignSystemWeftContribution
import run.thespot.weft.navigation.WeftNavEntry

@Module(includes = [HomeModule::class])
@ComponentScan
@Configuration
class AppWeftModule {
    @Single fun weft(contributions: List<WeftContribution>): Weft = Weft(contributions)
    @Single(binds = [WeftContribution::class])
    fun montage(): MontageDesignSystemWeftContribution = MontageDesignSystemWeftContribution()
}
@KoinApplication
class AppKoinApplication

val runtime by lazy {
    val graph = startKoin<AppKoinApplication> {}.koin
    check(graph.getAll<WeftNavEntry>().isNotEmpty())
    graph.get<Weft>().also { it.get<WeftDesignSystem>() }
}
