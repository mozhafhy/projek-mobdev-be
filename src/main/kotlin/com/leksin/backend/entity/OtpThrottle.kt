package com.leksin.backend.entity

import com.leksin.backend.otp.OtpPolicy
import com.leksin.backend.otp.OtpResendBlock
import com.leksin.backend.otp.OtpStatus
import com.leksin.backend.time.secondsUntil
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "otp_throttles")
class OtpThrottle(
    @Id
    @Column(name = "subject_key", length = 64)
    var subjectKey: String,
) {
    @ElementCollection
    @CollectionTable(name = "otp_throttle_issuances", joinColumns = [JoinColumn(name = "subject_key")])
    @Column(name = "issued_at", nullable = false)
    var issuances: MutableList<Instant> = mutableListOf()

    @Column(name = "attempts_remaining", nullable = false)
    var attemptsRemaining: Int = 0

    @Column(name = "last_issued_at", nullable = false)
    var lastIssuedAt: Instant = Instant.EPOCH

    fun status(now: Instant, policy: OtpPolicy): OtpStatus {
        val expiresAt = latestExpiry(policy)
        val isExpired = expiresAt == null || !expiresAt.isAfter(now)

        return OtpStatus(
            expiresInSeconds = expiresAt?.let(now::secondsUntil) ?: 0,
            resendAvailableInSeconds = nextResendAt(now, policy)?.let(now::secondsUntil) ?: 0,
            attemptsRemaining = if (isExpired) 0 else attemptsRemaining,
            dailyRequestsRemaining = dailyRequestsRemaining(now, policy),
        )
    }

    fun resendBlock(now: Instant, policy: OtpPolicy): OtpResendBlock? {
        val blockedUntil = nextResendAt(now, policy)
        if (blockedUntil == null || !blockedUntil.isAfter(now)) return null

        return if (blockedUntil == quotaFreesAt(now, policy)) {
            OtpResendBlock.DAILY_LIMIT
        } else {
            OtpResendBlock.COOLDOWN
        }
    }

    fun hasDailyQuota(now: Instant, policy: OtpPolicy): Boolean =
        dailyRequestsRemaining(now, policy) > 0

    fun hasUsableCode(now: Instant, policy: OtpPolicy): Boolean =
        status(now, policy).attemptsRemaining > 0

    fun recordIssuance(now: Instant, policy: OtpPolicy) {
        issuances.removeIf { !it.isAfter(now.minus(policy.quotaWindow)) }
        issuances.add(now)
        lastIssuedAt = now
        attemptsRemaining = policy.maxFailedAttempts
    }

    fun registerFailedAttempt() {
        attemptsRemaining = (attemptsRemaining - 1).coerceAtLeast(0)
    }

    fun consumeCode() {
        attemptsRemaining = 0
    }

    fun absorb(previous: OtpThrottle) {
        issuances.addAll(previous.issuances)
        lastIssuedAt = maxOf(lastIssuedAt, previous.lastIssuedAt)
        attemptsRemaining = previous.attemptsRemaining
    }

    private fun latestExpiry(policy: OtpPolicy): Instant? =
        issuances.maxOrNull()?.plus(policy.expiration)

    private fun nextResendAt(now: Instant, policy: OtpPolicy): Instant? =
        listOfNotNull(latestExpiry(policy), quotaFreesAt(now, policy)).maxOrNull()

    private fun quotaFreesAt(now: Instant, policy: OtpPolicy): Instant? =
        issuancesInWindow(now, policy)
            .sortedDescending()
            .getOrNull(policy.maxDailyRequests - 1)
            ?.plus(policy.quotaWindow)

    private fun dailyRequestsRemaining(now: Instant, policy: OtpPolicy): Int =
        (policy.maxDailyRequests - issuancesInWindow(now, policy).size).coerceAtLeast(0)

    private fun issuancesInWindow(now: Instant, policy: OtpPolicy): List<Instant> =
        issuances.filter { it.isAfter(now.minus(policy.quotaWindow)) }
}
