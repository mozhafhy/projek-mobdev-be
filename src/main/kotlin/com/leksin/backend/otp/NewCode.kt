package com.leksin.backend.otp

/** Deliberately not a data class: a generated toString() would expose the code. */
class NewCode(
    val plainText: String,
    val hash: String,
)
