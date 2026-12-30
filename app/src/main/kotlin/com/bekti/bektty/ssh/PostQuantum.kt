package com.bekti.bektty.ssh

import com.bekti.bektty.diag.Logger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import org.bouncycastle.jcajce.CompositePrivateKey
import org.bouncycastle.jcajce.CompositePublicKey
import org.bouncycastle.jcajce.spec.MLDSAParameterSpec
import org.bouncycastle.jce.provider.BouncyCastleProvider

/**
 * Gives sshlib the ML-DSA-44 with Ed25519 signatures behind ssh-mldsa44-ed25519 keys. sshlib looks for them
 * in the installed security providers, and Android 14 and earlier have none.
 *
 * Android has a cut-down Bouncy Castle of its own under the name BC, which the app must not replace. So this
 * provider has another name, and offers only this algorithm from the full library.
 */
object PostQuantum {
    private const val NAME = "BekTTY"
    private const val ALGORITHM = "MLDSA44-Ed25519-SHA512"
    private val SERVICES = listOf("KeyFactory", "Signature")

    /** The full library, not installed itself. Null until [install], or if that failed. */
    private var library: Provider? = null

    private class Mldsa(source: Provider) : Provider(NAME, 1.0, "ML-DSA for SSH keys, from Bouncy Castle") {
        init {
            for (type in SERVICES) {
                putService(Delegate(this, checkNotNull(source.getService(type, ALGORITHM)) { "no $type" }))
            }
        }
    }

    private class Delegate(owner: Provider, private val service: Provider.Service) :
        Provider.Service(owner, service.type, ALGORITHM, service.className, null, null) {
        override fun newInstance(parameter: Any?): Any = service.newInstance(parameter)

        override fun supportsParameter(parameter: Any?) = service.supportsParameter(parameter)
    }

    /**
     * Installs the provider, once, when the app starts. Only these keys need it, so a failure is logged and
     * leaves the app working with the others.
     */
    @Synchronized
    fun install() {
        if (library == null) library = install(::BouncyCastleProvider)
    }

    /** Installs the algorithm from the library that [load] makes. Returns that, or null when it can't. */
    internal fun install(load: () -> Provider): Provider? = try {
        load().also {
            // Another provider with the name stays, and this one isn't added.
            check(Security.addProvider(Mldsa(it)) > 0) { "$NAME is installed already" }
        }
    } catch (error: Throwable) {
        // Bouncy Castle throws an InternalError when it can't set up one of its algorithms.
        if (error !is Exception && error !is LinkageError && error !is InternalError) throw error
        Logger("keys").warn("post-quantum keys are unavailable", error)
        null
    }

    /**
     * Generates both halves of a key and joins them. Bouncy Castle can do this in one call, but then it looks for
     * itself by the name BC, and finds Android's. Throws [IllegalStateException] if [install] failed.
     */
    internal fun generate(): KeyPair {
        val source = checkNotNull(library) { "Post-quantum keys are unavailable" }
        // Without a source of random numbers, this looks for one in Bouncy Castle that release builds drop.
        val mldsa = KeyPairGenerator.getInstance("ML-DSA-44", source)
            .apply { initialize(MLDSAParameterSpec.ml_dsa_44, SecureRandom()) }.generateKeyPair()
        val ed25519 = KeyPairGenerator.getInstance("Ed25519", source).generateKeyPair()
        return KeyPair(
            CompositePublicKey.builder(ALGORITHM)
                .addPublicKey(mldsa.public, source).addPublicKey(ed25519.public, source).build(),
            CompositePrivateKey.builder(ALGORITHM)
                .addPrivateKey(mldsa.private, source).addPrivateKey(ed25519.private, source).build()
        )
    }
}
