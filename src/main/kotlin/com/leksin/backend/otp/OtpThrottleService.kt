package com.leksin.backend.otp

import com.leksin.backend.entity.OtpThrottle
import com.leksin.backend.exception.OtpThrottledException
import com.leksin.backend.repository.OtpThrottleRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

@Service
@Transactional
class OtpThrottleService(
    private val repository: OtpThrottleRepository,
    private val policy: OtpPolicy,
    private val clock: Clock,
) {

    fun issueForResend(subject: OtpSubject): OtpStatus {
        val now = clock.instant()
        val throttle = lockOrCreate(subject)

        throttle.resendBlock(now, policy)?.let {
            throw OtpThrottledException(it, throttle.status(now, policy))
        }
        throttle.recordIssuance(now, policy)

        return throttle.status(now, policy)
    }

    /** Skips the cooldown, for codes that must go to a new email address. */
    fun tryIssueReplacement(subject: OtpSubject): Boolean {
        val now = clock.instant()
        val throttle = lockOrCreate(subject)
        if (!throttle.hasDailyQuota(now, policy)) return false

        throttle.recordIssuance(now, policy)
        return true
    }

    fun lock(subject: OtpSubject): OtpThrottle? =
        repository.findForUpdate(subject.key)

    fun status(subject: OtpSubject): OtpStatus =
        (lock(subject) ?: OtpThrottle(subject.key)).status(clock.instant(), policy)

    fun consumeCode(subject: OtpSubject) {
        lock(subject)?.consumeCode()
    }

    fun reset(subject: OtpSubject) {
        lock(subject)?.let(::delete)
    }

    fun transfer(from: OtpSubject, to: OtpSubject) {
        val previous = lock(from) ?: return
        lockOrCreate(to).absorb(previous)
        delete(previous)
    }

    fun purgeStale() {
        val cutoff = clock.instant().minus(policy.quotaWindow)
        repository.deleteAll(repository.findStaleForUpdate(cutoff))
    }

    private fun lockOrCreate(subject: OtpSubject): OtpThrottle {
        repository.insertIfAbsent(subject.key, Instant.EPOCH)
        return checkNotNull(lock(subject)) { "OTP throttle disappeared while being locked" }
    }

    private fun delete(throttle: OtpThrottle) {
        repository.delete(throttle)
        repository.flush()
    }
}
