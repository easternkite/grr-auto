import kotlin.test.*
import run.thespot.grrauto.runtime
import run.thespot.weft.core.designsystem.WeftDesignSystem
import org.koin.mp.KoinPlatform
import run.thespot.weft.navigation.WeftNavEntry

class GraphTest {
    @Test fun start() {
        assertNotNull(runtime.get<WeftDesignSystem>())
        assertEquals(1, KoinPlatform.getKoin().getAll<WeftNavEntry>().size)
    }
}
