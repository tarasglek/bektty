package com.bekti.bektty.session

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Signing in to [SshTestServer]. */
class ConnectorTest {
    private fun test(server: SshTestServer, body: suspend () -> Unit) =
        server.use { runBlocking { withTimeout(TIMEOUT_MS) { body() } } }

    private fun SshTestServer.connector(asker: Asker) = host().let { Connector(it, MemoryStore(it), asker) }

    @Test fun signsInWithAPassword() {
        val server = SshTestServer()
        test(server) {
            val connector = server.connector(TestAsker())
            val client = connector.connect()
            assertTrue(client.isAuthenticated)
            connector.disconnect(client)
        }
    }

    @Test fun dismissingTheServersQuestionsCancels() {
        val server = SshTestServer(asksCode = true)
        test(server) {
            val asker = TestAsker()
            try {
                server.connector(asker).connect()
                fail("Expected a failure")
            } catch (failure: ConnectFailure) {
                assertEquals(ConnectFailure.Reason.Canceled, failure.reason)
            }
            assertEquals(1, asker.asked.count { it is Prompt.Questions })
        }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
