package com.bekti.bektty.ssh

import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.Provider
import java.security.Signature
import java.util.Base64
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.connectbot.sshlib.SshException
import org.connectbot.sshlib.SshKeys
import org.connectbot.sshlib.SshSigning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks keys against OpenSSH's own ssh-keygen, when it is installed. */
class KeyCodecTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun generatedKeyMatchesSshKeygen() {
        val key = KeyCodec.generateEd25519()
        val file = privateKeyFile(key.privateKey)

        assertTrue(key.publicKey.startsWith("ssh-ed25519 "))
        assertEquals(key.publicKey, publicPart(sshKeygen("-y", "-f", file.path)))
        assertEquals(key.fingerprint, sshKeygen("-l", "-f", file.path).split(' ')[1])
        assertFalse(KeyCodec.isEncrypted(key.privateKey))
    }

    @Test
    fun generatesPostQuantumKeysThatSign() {
        PostQuantum.install()
        val key = KeyCodec.generatePostQuantum()
        val blob = ByteBuffer.wrap(SshSigning.sign(POST_QUANTUM, key.privateKey, null, "data".toByteArray()))
        assertEquals(POST_QUANTUM, blob.string().decodeToString())
        val signature = blob.string()

        assertTrue(key.publicKey.startsWith("$POST_QUANTUM "))
        assertFalse(KeyCodec.isEncrypted(key.privateKey))
        assertEquals(key.publicKey, KeyCodec.parse(key.privateKey).publicKey)
        assertTrue(verifies(key, "data".toByteArray(), signature))
        assertFalse(verifies(key, "Data".toByteArray(), signature))
        // The signature holds one of each kind, and both must be right.
        for (index in listOf(0, signature.lastIndex)) {
            val changed = signature.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
            assertFalse(verifies(key, "data".toByteArray(), changed))
        }
    }

    /** Whatever goes wrong reaches the log, not the app that is starting, and leaves an earlier provider alone. */
    @Test
    fun aFailedInstallThrowsNothing() {
        PostQuantum.install()
        assertNull(PostQuantum.install { throw InternalError("cannot create instance") })
        assertNull(PostQuantum.install { throw NoClassDefFoundError("org/bouncycastle") })
        // A library without the algorithm, and a second provider with the same name.
        assertNull(PostQuantum.install { object : Provider("empty", 1.0, "") {} })
        assertNull(PostQuantum.install(::BouncyCastleProvider))
        assertTrue(KeyCodec.generatePostQuantum().publicKey.startsWith(POST_QUANTUM))
    }

    /** The key and the signature, of a file with the text "data", are from ssh-keygen in OpenSSH 10.6. */
    @Test
    fun agreesWithOpenSshOnPostQuantumKeys() {
        PostQuantum.install()
        val key = KeyCodec.parse(resource("mldsa44-ed25519-test-key"))
        assertEquals(publicPart(resource("mldsa44-ed25519-test-key.pub")), key.publicKey)

        // PROTOCOL.sshsig: the magic, a version, then the public key, namespace, a reserved field, the hash's
        // name, and the signature. The signed data is the same without the version and key, and with the hash.
        val armored = resource("mldsa44-ed25519-test-key.sig").trim().lines().drop(1).dropLast(1).joinToString("")
        val file = ByteBuffer.wrap(Base64.getDecoder().decode(armored))
        val magic = ByteArray(6).also(file::get)
        file.getInt()
        val (_, namespace, reserved, hash) = List(4) { file.string() }
        val signature = ByteBuffer.wrap(file.string())
        assertEquals(POST_QUANTUM, signature.string().decodeToString())
        assertEquals("sha512", hash.decodeToString())
        val digest = MessageDigest.getInstance("SHA-512").digest("data".toByteArray())
        val signed = listOf(namespace, reserved, hash, digest).fold(magic) { data, field ->
            data + ByteBuffer.allocate(Int.SIZE_BYTES).putInt(field.size).array() + field
        }
        assertTrue(verifies(key, signed, signature.string()))
    }

    @Test
    fun parsesKeysFromSshKeygen() {
        for (type in listOf("ed25519", "ecdsa", "rsa")) {
            val file = File(folder.root, type)
            sshKeygen("-t", type, "-N", "", "-C", "test", "-f", file.path)

            val key = KeyCodec.parse(file.readText())

            assertEquals(publicPart(File("${file.path}.pub").readText()), key.publicKey)
        }
    }

    @Test
    fun parsesEncryptedKeyWithPassphrase() {
        val file = File(folder.root, "encrypted")
        sshKeygen("-t", "ed25519", "-N", "correct horse", "-C", "test", "-f", file.path)
        val text = file.readText()

        assertTrue(KeyCodec.isEncrypted(text))
        assertThrows(SshException::class.java) { KeyCodec.parse(text, "wrong") }
        val key = KeyCodec.parse(text, "correct horse")
        assertEquals(publicPart(File("${file.path}.pub").readText()), key.publicKey)
        assertFalse(KeyCodec.isEncrypted(key.privateKey))
    }

    @Test
    fun rejectsText() {
        assertFalse(KeyCodec.isEncrypted("not a key"))
        assertThrows(SshException::class.java) { KeyCodec.parse("not a key") }
    }

    private companion object {
        const val POST_QUANTUM = "ssh-mldsa44-ed25519"
    }

    private fun resource(name: String) = checkNotNull(javaClass.getResource(name)).readText()

    private fun ByteBuffer.string() = ByteArray(getInt()).also(::get)

    private fun verifies(key: ParsedKey, data: ByteArray, signature: ByteArray) =
        Signature.getInstance("MLDSA44-Ed25519-SHA512").run {
            initVerify(SshKeys.decodePemPrivateKey(key.privateKey, null).public)
            update(data)
            // Bouncy Castle may throw for a signature that isn't well formed, instead of refusing it.
            runCatching { verify(signature) }.getOrDefault(false)
        }

    private fun privateKeyFile(text: String) = folder.newFile().apply {
        writeText(text)
        setReadable(false, false)
        setReadable(true, true)
    }

    /** The algorithm and key of an authorized_keys line, without its comment. */
    private fun publicPart(line: String) = line.trim().split(' ').take(2).joinToString(" ")

    private fun sshKeygen(vararg args: String): String {
        assumeTrue("ssh-keygen is not installed", File("/usr/bin/ssh-keygen").canExecute())
        val process = ProcessBuilder("ssh-keygen", "-q", *args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
        return output
    }
}
