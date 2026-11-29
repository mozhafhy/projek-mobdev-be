package com.leksin.backend.otp

import java.time.Instant

interface IssuedOtp {
    val codeHash: String
    var usedAt: Instant?
}
