package com.zyvo.stockora.util

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object Passwords {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH = 256

    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun hash(password: String, saltB64: String): String {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun verify(password: String, saltB64: String, expectedHash: String): Boolean {
        if (saltB64.isBlank() || expectedHash.isBlank()) return false
        return runCatching {
            val actual = hash(password, saltB64)
            var diff = 0
            if (actual.length != expectedHash.length) return@runCatching false
            for (i in actual.indices) diff = diff or (actual[i].code xor expectedHash[i].code)
            diff == 0
        }.getOrDefault(false)
    }
}
