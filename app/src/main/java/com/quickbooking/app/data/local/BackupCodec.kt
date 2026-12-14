package com.quickbooking.app.data.local

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted backup envelope (pure JVM — `java.util.Base64` only, no Android
 * APIs, so unit tests can round-trip it).
 *
 * Envelope JSON: {"app":"QuickBooking","v":1,"kdf":"PBKDF2WithHmacSHA256","iter":120000,
 * "salt":<b64>,"iv":<b64>,"data":<b64>} with AES/GCM/NoPadding and a 256-bit
 * PBKDF2-derived key; fresh 16B salt + 12B IV per encryption.
 */
object BackupCodec {

    const val APP_ID = "QuickBooking"
    const val VERSION = 1
    const val KDF = "PBKDF2WithHmacSHA256"
    const val ITERATIONS = 120_000

    const val WRONG_PASSWORD_MESSAGE = "Wrong password or corrupted backup"

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun encrypt(plainJson: String, password: String): String {
        require(password.isNotBlank()) { "Password is required" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val key = deriveKey(password, salt, ITERATIONS)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val data = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        val encoder = Base64.getEncoder()
        val envelope = JsonObject().apply {
            addProperty("app", APP_ID)
            addProperty("v", VERSION)
            addProperty("kdf", KDF)
            addProperty("iter", ITERATIONS)
            addProperty("salt", encoder.encodeToString(salt))
            addProperty("iv", encoder.encodeToString(iv))
            addProperty("data", encoder.encodeToString(data))
        }
        return envelope.toString()
    }

    /**
     * @throws IllegalArgumentException with [WRONG_PASSWORD_MESSAGE] on AEAD failure
     * (wrong password or tampered data) and on a malformed envelope.
     */
    fun decrypt(envelopeJson: String, password: String): String {
        require(password.isNotBlank()) { "Password is required" }
        val envelope = parseEnvelope(envelopeJson)
            ?: throw IllegalArgumentException(WRONG_PASSWORD_MESSAGE)
        val iter = envelope.intOrDefault("iter", ITERATIONS).takeIf { it > 0 } ?: ITERATIONS
        val salt = decode(envelope.stringOrEmpty("salt"))
        val iv = decode(envelope.stringOrEmpty("iv"))
        val data = decode(envelope.stringOrEmpty("data"))
        if (salt == null || iv == null || data == null || salt.isEmpty() || iv.isEmpty() || data.isEmpty()) {
            throw IllegalArgumentException(WRONG_PASSWORD_MESSAGE)
        }
        return try {
            val key = deriveKey(password, salt, iter)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (ex: Exception) {
            // AEADBadTagException (wrong password / corruption) and friends.
            throw IllegalArgumentException(WRONG_PASSWORD_MESSAGE, ex)
        }
    }

    fun isBackupEnvelope(text: String): Boolean {
        val envelope = parseEnvelope(text) ?: return false
        return envelope.stringOrEmpty("app") == APP_ID &&
            envelope.intOrDefault("v", -1) == VERSION &&
            envelope.stringOrEmpty("kdf") == KDF &&
            envelope.stringOrEmpty("salt").isNotBlank() &&
            envelope.stringOrEmpty("iv").isNotBlank() &&
            envelope.stringOrEmpty("data").isNotBlank()
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int) =
        SecretKeySpec(
            SecretKeyFactory.getInstance(KDF)
                .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS))
                .encoded,
            "AES"
        )

    private fun parseEnvelope(text: String): JsonObject? {
        if (text.isBlank()) return null
        val root = runCatching { JsonParser.parseString(text.trim()) }.getOrNull() ?: return null
        return if (root.isJsonObject) root.asJsonObject else null
    }

    private fun decode(value: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(value) }.getOrNull()

    private fun JsonObject.stringOrEmpty(name: String): String =
        runCatching {
            val el = get(name)
            if (el != null && el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else ""
        }.getOrDefault("")

    private fun JsonObject.intOrDefault(name: String, default: Int): Int =
        runCatching {
            val el = get(name)
            if (el != null && el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asInt else default
        }.getOrDefault(default)
}
