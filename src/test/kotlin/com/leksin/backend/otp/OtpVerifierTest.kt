package com.leksin.backend.otp

import com.leksin.backend.entity.OtpThrottle
import com.leksin.backend.exception.InvalidOtpException
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class OtpVerifierTest {

    private val now = Instant.parse("2026-11-28T04:00:00Z")
    private val policy = OtpPolicy()
    private val subject = OtpSubject.parent("parent01")
    private val throttle = OtpThrottle(subject.key).apply { recordIssuance(now, policy) }

    private val throttleService = mock<OtpThrottleService> {
        on { lock(subject) } doReturn throttle
    }
    private val encoder = mock<OtpEncoder> {
        on { encode(any()) } doReturn "decoy-hash"
        on { matches("123456", "real-hash") } doReturn true
    }
    private val verifier = OtpVerifier(throttleService, encoder, policy, Clock.fixed(now, ZoneOffset.UTC))

    private class TestOtp(
        override val codeHash: String = "real-hash",
        override var usedAt: Instant? = null,
    ) : IssuedOtp

    @Test
    fun `correct code consumes the OTP`() {
        val otp = TestOtp()

        assertSame(otp, verifier.verify(subject, "123456") { otp })

        assertEquals(now, otp.usedAt)
        assertEquals(0, throttle.attemptsRemaining)
    }

    @Test
    fun `last failed attempt revokes the OTP`() {
        val otp = TestOtp()

        val remaining = List(policy.maxFailedAttempts) { failedAttempt(otp).otp.attemptsRemaining }

        assertEquals(listOf(2, 1, 0), remaining)
        assertNotNull(otp.usedAt)
    }

    @Test
    fun `subject without an account counts attempts the same way`() {
        assertEquals(2, failedAttempt(otp = null).otp.attemptsRemaining)
    }

    private fun failedAttempt(otp: TestOtp?): InvalidOtpException {
        return assertFailsWith { verifier.verify(subject, "000001") { otp } }
    }
}
