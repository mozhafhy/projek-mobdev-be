package com.leksin.backend.security

import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

@Component
class RegistrationTokenCodec {
    private val secureRandom = SecureRandom()

    fun generate(): String {
        val bytes = ByteArray(TOKEN_BYTES).also(secureRandom::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** A fast hash suffices for a 256-bit random token and keeps it searchable. */
    fun hash(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
        return HexFormat.of().formatHex(digest)
    }

    private companion object {
        const val TOKEN_BYTES = 32
    }
}
