package com.leksin.backend.entity

import com.leksin.backend.otp.OtpPolicy
import com.leksin.backend.otp.OtpResendBlock
import com.leksin.backend.otp.OtpStatus
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OtpThrottleTest {

    private val start = Instant.parse("2026-11-28T04:00:00Z")
    private val policy = OtpPolicy()
    private val throttle = OtpThrottle("subject")

    @Test
    fun `unused subject may request immediately`() {
        assertEquals(OtpStatus(0, 0, 0, 10), throttle.status(start, policy))
        assertNull(throttle.resendBlock(start, policy))
    }

    @Test
    fun `resend is blocked until the code expires`() {
        issue(start)
        val justBeforeExpiry = start.plus(policy.expiration).minusMillis(1)

        assertEquals(OtpResendBlock.COOLDOWN, throttle.resendBlock(justBeforeExpiry, policy))
        assertEquals(1, throttle.status(justBeforeExpiry, policy).resendAvailableInSeconds)
        assertNull(throttle.resendBlock(start.plus(policy.expiration), policy))
    }

    @Test
    fun `exhausted attempts do not shorten the cooldown`() {
        issue(start)

        repeat(policy.maxFailedAttempts + 1) { throttle.registerFailedAttempt() }

        assertEquals(OtpStatus(120, 120, 0, 9), throttle.status(start, policy))
        assertEquals(OtpResendBlock.COOLDOWN, throttle.resendBlock(start, policy))
    }

    @Test
    fun `expired code has no remaining attempts`() {
        issue(start)

        assertEquals(OtpStatus(0, 0, 0, 9), throttle.status(start.plus(policy.expiration), policy))
    }

    @Test
    fun `daily limit lasts until the oldest code leaves the rolling window`() {
        val last = issueDailyQuota()
        val quotaFreesAt = start.plus(policy.quotaWindow)

        assertEquals(OtpResendBlock.DAILY_LIMIT, throttle.resendBlock(last, policy))
        assertEquals(
            Duration.between(last, quotaFreesAt).seconds,
            throttle.status(last, policy).resendAvailableInSeconds,
        )
        assertNull(throttle.resendBlock(quotaFreesAt, policy))
        assertEquals(1, throttle.status(quotaFreesAt, policy).dailyRequestsRemaining)
    }

    @Test
    fun `absorbing a previous subject keeps its quota and attempts`() {
        issue(start)
        throttle.registerFailedAttempt()
        val renamed = OtpThrottle("renamed")

        renamed.absorb(throttle)

        assertEquals(OtpStatus(120, 120, 2, 9), renamed.status(start, policy))
    }

    private fun issue(at: Instant) = throttle.recordIssuance(at, policy)

    private fun issueDailyQuota(): Instant {
        val issueTimes = List(policy.maxDailyRequests) {
            start.plus(policy.expiration.multipliedBy(it.toLong()))
        }
        issueTimes.forEach(::issue)

        return issueTimes.last()
    }
}
