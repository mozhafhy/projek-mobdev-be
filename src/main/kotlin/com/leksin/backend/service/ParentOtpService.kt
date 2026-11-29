package com.leksin.backend.service

import com.leksin.backend.dto.request.ParentOtpVerifyRequest
import com.leksin.backend.entity.Parent
import com.leksin.backend.entity.ParentOtp
import com.leksin.backend.exception.InvalidOtpException
import com.leksin.backend.otp.OtpEmailRequested
import com.leksin.backend.otp.OtpEncoder
import com.leksin.backend.otp.OtpGenerator
import com.leksin.backend.otp.OtpPolicy
import com.leksin.backend.otp.OtpSupport
import com.leksin.backend.otp.NewCode
import com.leksin.backend.otp.OtpStatus
import com.leksin.backend.otp.OtpSubject
import com.leksin.backend.otp.OtpThrottleService
import com.leksin.backend.otp.OtpVerifier
import com.leksin.backend.repository.ParentOtpRepository
import com.leksin.backend.repository.ParentRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
@Transactional(readOnly = true)
class ParentOtpService(
    private val parentRepository: ParentRepository,
    private val parentOtpRepository: ParentOtpRepository,
    private val otpGenerator: OtpGenerator,
    private val otpEncoder: OtpEncoder,
    private val otpPolicy: OtpPolicy,
    private val otpSupport: OtpSupport,
    private val clock: Clock,
    private val eventPublisher: ApplicationEventPublisher,
    private val pendingRegistrationService: PendingRegistrationService,
    private val otpThrottleService: OtpThrottleService,
    private val otpVerifier: OtpVerifier,
) {

    /** Starts a fresh quota, so earlier probes of the username cannot starve a new account. */
    @Transactional
    fun sendInitialOtp(parent: Parent): OtpStatus {
        otpThrottleService.reset(parent.otpSubject())
        sendReplacementOtp(parent)

        return currentStatus(parent)
    }

    @Transactional
    fun sendReplacementOtp(parent: Parent): Boolean {
        if (!otpThrottleService.tryIssueReplacement(parent.otpSubject())) return false

        deliver(parent, newCode())
        return true
    }

    @Transactional
    fun currentStatus(parent: Parent): OtpStatus =
        otpThrottleService.status(parent.otpSubject())

    @Transactional
    fun invalidateActiveOtp(parent: Parent) {
        expireStoredOtp(parent)
        otpThrottleService.consumeCode(parent.otpSubject())
    }

    @Transactional
    fun requestOtp(username: String): OtpStatus {
        val parent = parentRepository.findByUsernameForUpdate(username)
        val status = otpThrottleService.issueForResend(OtpSubject.parent(username))

        // Hashed even without a recipient, so response time does not reveal the account.
        val newCode = newCode()
        parent?.takeUnless { it.emailVerified }?.let { deliver(it, newCode) }

        return status
    }

    @Transactional(noRollbackFor = [InvalidOtpException::class])
    fun verifyOtp(request: ParentOtpVerifyRequest) {
        val parent = parentRepository.findByUsernameForUpdate(request.username)
        val unverifiedParent = parent?.takeUnless { it.emailVerified }

        val verifiedParent = otpVerifier.verify(OtpSubject.parent(request.username), request.code) {
            unverifiedParent?.let(::findActiveOtp)
        }.parent

        verifiedParent.emailVerified = true
        pendingRegistrationService.close(verifiedParent)
    }

    private fun newCode(): NewCode {
        val code = otpGenerator.generate()
        return NewCode(code, otpEncoder.encode(code))
    }

    private fun deliver(parent: Parent, newCode: NewCode) {
        expireStoredOtp(parent)
        val now = clock.instant()

        parentOtpRepository.save(
            ParentOtp(
                parent = parent,
                codeHash = newCode.hash,
                expiresAt = now.plus(otpPolicy.expiration),
                createdAt = now,
            )
        )

        eventPublisher.publishEvent(
            OtpEmailRequested(
                recipient = parent.email,
                subject = "LEKSIN Email Verification",
                text = """
                    Your LEKSIN verification code is ${newCode.plainText}.
        
                    This code expires in ${otpSupport.expirationMinutes} minutes.
                    Do not share this code with anyone.
                """.trimIndent(),
            )
        )
    }

    private fun expireStoredOtp(parent: Parent) {
        findActiveOtp(parent)?.usedAt = clock.instant()
    }

    private fun findActiveOtp(parent: Parent): ParentOtp? =
        parent.id?.let { parentOtpRepository.findLatestValidByParentId(it, clock.instant()) }

    private fun Parent.otpSubject(): OtpSubject = OtpSubject.parent(username)
}
