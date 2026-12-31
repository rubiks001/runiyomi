package runiyomi.source

import eu.kanade.presentation.util.unknownHost
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.UnknownHostException

class UnknownHostTest {

    private val android = "Unable to resolve host \"api.example.org\": No address associated with hostname"

    @Test
    fun `finds the address in what Android says`() {
        UnknownHostException(android).unknownHost shouldBe "api.example.org"
        UnknownHostException("api.example.org").unknownHost shouldBe "api.example.org"
        UnknownHostException().unknownHost shouldBe ""
    }

    @Test
    fun `finds it when an extension wrapped it`() {
        IOException(android).unknownHost shouldBe "api.example.org"
        Exception("Failed", UnknownHostException(android)).unknownHost shouldBe "api.example.org"
    }

    @Test
    fun `leaves other errors alone`() {
        IOException("Failed to connect to api.example.org/10.0.0.1:443").unknownHost shouldBe null
        IOException().unknownHost shouldBe null
    }
}
