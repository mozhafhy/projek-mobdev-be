package com.leksin.backend.otp

import com.leksin.backend.exception.InvalidOtpException
import org.springframework.stereotype.Component
import java.time.Clock

/**
 * Runs inside the caller's transaction, which must not roll back on [InvalidOtpException].
 * It is deliberately not transactional itself, so that failed attempts are committed.
 */
@Component
class OtpVerifier(
    private val throttleService: OtpThrottleService,
    private val encoder: OtpEncoder,
    private val policy: OtpPolicy,
    private val clock: Clock,
) {
    /** Compared when no real code exists, so that both cases cost the same hashing time. */
    private val decoyHash: String by lazy { encoder.encode("000000") }

    fun <T : IssuedOtp> verify(
        subject: OtpSubject,
        code: String,
        findActiveOtp: () -> T?,
    ): T {
        val now = clock.instant()
        val throttle = throttleService.lock(subject)
        if (throttle == null || !throttle.hasUsableCode(now, policy)) {
            throw InvalidOtpException(throttleService.status(subject))
        }

        val otp = findActiveOtp()
        val isMatch = encoder.matches(code, otp?.codeHash ?: decoyHash)
        if (otp != null && isMatch) {
            otp.usedAt = now
            throttle.consumeCode()
            return otp
        }

        throttle.registerFailedAttempt()
        if (!throttle.hasUsableCode(now, policy)) otp?.usedAt = now
        throw InvalidOtpException(throttle.status(now, policy))
    }
}
