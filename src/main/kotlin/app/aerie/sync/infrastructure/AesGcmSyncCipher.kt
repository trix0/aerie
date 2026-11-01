package app.aerie.sync.infrastructure

import app.aerie.sync.application.SyncCipher
import app.aerie.sync.application.SyncException
import app.aerie.sync.application.WrongPassword
import app.aerie.sync.domain.SyncKey
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Adapter: AES-256-GCM with a key from PBKDF2-HMAC-SHA256 (JDK only). Sealed layout:
 * `AERIE-SYNC` · version (1 byte) · rounds (4 bytes) · salt length (1 byte) · salt · nonce (12 bytes) · ciphertext+tag.
 * Everything before the ciphertext is authenticated too, so the rounds or salt cannot be swapped unnoticed.
 */
class AesGcmSyncCipher(private val iterations: Int = DEFAULT_ITERATIONS) : SyncCipher {
    private val random = SecureRandom()

    override fun newKey(password: CharArray): SyncKey {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        return SyncKey(salt, iterations, derive(password, salt, iterations))
    }

    override fun keyFor(password: CharArray, sealed: ByteArray): SyncKey {
        val header = Header.read(sealed)
        return SyncKey(header.salt, header.iterations, derive(password, header.salt, header.iterations))
    }

    override fun seal(key: SyncKey, plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val head = Header(key.iterations, key.salt, nonce).bytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.secret, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(head)
        return head + cipher.doFinal(plain)
    }

    override fun open(key: SyncKey, sealed: ByteArray): ByteArray {
        val header = Header.read(sealed)
        if (!header.salt.contentEquals(key.salt) || header.iterations != key.iterations) throw WrongPassword()
        val head = header.bytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.secret, "AES"), GCMParameterSpec(TAG_BITS, header.nonce))
        cipher.updateAAD(head)
        return try {
            cipher.doFinal(sealed, head.size, sealed.size - head.size)
        } catch (_: AEADBadTagException) {
            throw WrongPassword()
        }
    }

    private class Header(val iterations: Int, val salt: ByteArray, val nonce: ByteArray) {
        fun bytes(): ByteArray = ByteBuffer.allocate(MAGIC.size + 1 + 4 + 1 + salt.size + nonce.size)
            .put(MAGIC).put(VERSION).putInt(iterations).put(salt.size.toByte()).put(salt).put(nonce).array()

        companion object {
            fun read(sealed: ByteArray): Header {
                val notOurs = SyncException("The repository holds a file that is not an Aerie snapshot.")
                if (sealed.size < MAGIC.size + 6 || !sealed.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw notOurs
                val b = ByteBuffer.wrap(sealed, MAGIC.size, sealed.size - MAGIC.size)
                if (b.get() != VERSION) throw SyncException("The snapshot comes from a newer Aerie: update Aerie first.")
                val iterations = b.int
                val saltSize = b.get().toInt() and 0xFF
                if (iterations !in 1..MAX_ITERATIONS || b.remaining() < saltSize + NONCE_BYTES + TAG_BITS / 8) throw notOurs
                val salt = ByteArray(saltSize).also { b.get(it) }
                val nonce = ByteArray(NONCE_BYTES).also { b.get(it) }
                return Header(iterations, salt, nonce)
            }
        }
    }

    companion object {
        /** OWASP's 2023 advice for PBKDF2-HMAC-SHA256; about half a second, once per connect or restore. */
        const val DEFAULT_ITERATIONS = 600_000
        private const val MAX_ITERATIONS = 10_000_000
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val KEY_BITS = 256
        private const val VERSION: Byte = 1
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private val MAGIC = "AERIE-SYNC".encodeToByteArray()

        private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
            try {
                return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }
    }
}
