package run.thespot.grrauto.core.network
import kotlin.test.*

class TarTest {
    @Test fun selectsConfiguredLogAndRemovesSecrets() {
        fun member(name: String, text: String): ByteArray {
            val bytes = text.toByteArray()
            val data = ByteArray(1024)
            name.toByteArray().copyInto(data)
            bytes.size.toString(8).toByteArray().copyInto(data,124)
            bytes.copyInto(data,512)
            return data
        }
        val tar = member("other.log","ignored") + member("aa.log","hello\nwpa_passphrase=hidden\nworld") + ByteArray(512)
        assertEquals("hello\nworld", readTar(tar.inputStream(),"aa.log"))
        assertFails { readTar(ByteArray(10).inputStream(),"aa.log") }
    }
}
