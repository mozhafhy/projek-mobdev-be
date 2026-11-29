package com.leksin.backend.otp

import java.security.MessageDigest
import java.util.HexFormat

/** The requested identifier, whether or not an account exists for it. */
@ConsistentCopyVisibility
data class OtpSubject private constructor(val key: String) {

    companion object {
        fun parent(username: String): OtpSubject = of("parent", username)

        fun child(parentUsername: String, nickname: String): OtpSubject =
            of("child", parentUsername, nickname)

        private fun of(vararg parts: String): OtpSubject {
            val unambiguous = parts.joinToString(separator = "") { "${it.length}:$it" }
            val digest = MessageDigest.getInstance("SHA-256").digest(unambiguous.toByteArray())
            return OtpSubject(HexFormat.of().formatHex(digest))
        }
    }
}
