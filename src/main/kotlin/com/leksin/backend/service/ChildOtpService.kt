package com.leksin.backend.service

import com.leksin.backend.dto.request.ChildOtpRequest
import com.leksin.backend.dto.request.ChildOtpVerifyRequest
import com.leksin.backend.dto.response.AuthResponse
import com.leksin.backend.entity.ChildOtp
import com.leksin.backend.entity.Children
import com.leksin.backend.entity.Role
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
import com.leksin.backend.repository.ChildOtpRepository
import com.leksin.backend.repository.ChildRepository
import com.leksin.backend.security.JwtService
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
@Transactional(readOnly = true)
class ChildOtpService(
    private val childRepository: ChildRepository,
    private val childOtpRepository: ChildOtpRepository,
    private val otpGenerator: OtpGenerator,
    private val otpEncoder: OtpEncoder,
    private val otpPolicy: OtpPolicy,
    private val otpSupport: OtpSupport,
    private val clock: Clock,
    private val eventPublisher: ApplicationEventPublisher,
    private val jwtService: JwtService,
    private val otpThrottleService: OtpThrottleService,
    private val otpVerifier: OtpVerifier,
) {

    @Transactional
    fun requestOtp(request: ChildOtpRequest): OtpStatus {
        val child = findAndLockChild(
            request.parentUsername,
            request.nickname,
        )
        val status = otpThrottleService.issueForResend(
            OtpSubject.child(request.parentUsername, request.nickname)
        )

        // Hashed even without a recipient, so response time does not reveal the account.
        val newCode = newCode()
        child?.let { deliver(it, newCode) }

        return status
    }

    @Transactional(noRollbackFor = [InvalidOtpException::class])
    fun verifyOtp(request: ChildOtpVerifyRequest): AuthResponse {
        val candidate = findAndLockChild(
            request.parentUsername,
            request.nickname,
        )
        val subject = OtpSubject.child(request.parentUsername, request.nickname)

        val child = otpVerifier.verify(subject, request.code) {
            candidate?.let(::findActiveOtp)
        }.child

        return authenticate(child)
    }

    private fun newCode(): NewCode {
        val code = otpGenerator.generate()
        return NewCode(code, otpEncoder.encode(code))
    }

    private fun deliver(child: Children, newCode: NewCode) {
        val now = clock.instant()
        findActiveOtp(child)?.usedAt = now

        childOtpRepository.save(
            ChildOtp(
                child = child,
                codeHash = newCode.hash,
                expiresAt = now.plus(otpPolicy.expiration),
                createdAt = now,
            )
        )

        eventPublisher.publishEvent(
            OtpEmailRequested(
                recipient = child.parent.email,
                subject = "LEKSIN Child Login OTP",
                text = """
                    Your login code is ${newCode.plainText}.
                    It expires in ${otpSupport.expirationMinutes} minutes.
                """.trimIndent(),
            )
        )
    }

    private fun authenticate(child: Children): AuthResponse {
        val childId = child.id!!

        return AuthResponse(
            userId = childId,
            username = child.nickname,
            role = Role.CHILD.name,
            accessToken = jwtService.generateToken(
                childId,
                Role.CHILD,
            ),
            expiresIn = jwtService.expirationSeconds,
        )
    }

    private fun findActiveOtp(child: Children): ChildOtp? =
        childOtpRepository.findLatestValidByChildId(child.id!!, clock.instant())

    private fun findAndLockChild(parentUsername: String, nickname: String): Children? =
        childRepository.findByNicknameAndParentUsernameForUpdate(nickname, parentUsername)
}
