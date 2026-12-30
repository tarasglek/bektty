package com.bekti.bektty.session

import com.bekti.bektty.data.Host
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.keyboard.InteractiveChallenge
import org.apache.sshd.server.auth.keyboard.KeyboardInteractiveAuthenticator
import org.apache.sshd.server.auth.keyboard.PromptEntry
import org.apache.sshd.server.auth.keyboard.UserAuthKeyboardInteractiveFactory
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.session.ServerSession

/** A real SSH server on loopback, which takes [password], or with [asksCode] a password and a one-time code. */
internal class SshTestServer(asksCode: Boolean = false) : AutoCloseable {
    @Volatile var password = "secret"

    val server: SshServer = SshServer.setUpDefaultServer().apply {
        host = LOOPBACK
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        keyPairProvider = KeyPairProvider.wrap(keys.generateKeyPair())
        passwordAuthenticator = PasswordAuthenticator { _, given, _ -> given == password }
        if (asksCode) {
            userAuthFactories = listOf(UserAuthKeyboardInteractiveFactory.INSTANCE)
            keyboardInteractiveAuthenticator = AsksCode
        }
        start()
    }

    init {
        // Connections wait until the app has read whether Tailscale is on.
        Tailnet.ready.complete(Unit)
    }

    fun host() = Host(name = "test", address = LOOPBACK, port = server.port, username = "user")

    override fun close() = server.stop(true)

    private object AsksCode : KeyboardInteractiveAuthenticator {
        override fun generateChallenge(session: ServerSession, user: String, language: String, methods: String) =
            InteractiveChallenge().apply {
                interactionName = "Sign in"
                interactionInstruction = ""
                languageTag = language
                addPrompt(PromptEntry("Password: ", false))
                addPrompt(PromptEntry("Code: ", true))
            }

        override fun authenticate(session: ServerSession, user: String, answers: List<String>) = false
    }
}

/** Trusts every server, signs in with [password] while there is one, and dismisses everything else. */
internal class TestAsker(var password: String? = "secret") : Asker {
    val asked = mutableListOf<Prompt<*>>()

    override suspend fun <T> ask(prompt: Prompt<T>): T? {
        synchronized(asked) { asked += prompt }
        when (prompt) {
            is Prompt.TrustHost -> prompt.reply(Unit)
            is Prompt.Password -> prompt.reply(password?.let { PasswordAnswer(it, save = false) })
            else -> prompt.reply(null)
        }
        return prompt.answer.await()
    }
}
