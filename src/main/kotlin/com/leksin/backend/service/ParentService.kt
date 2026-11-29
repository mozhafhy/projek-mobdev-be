package com.leksin.backend.service

import com.leksin.backend.dto.request.ParentLoginRequest
import com.leksin.backend.dto.request.ParentProfileUpdateRequest
import com.leksin.backend.dto.request.ParentRegisterRequest
import com.leksin.backend.dto.response.AuthResponse
import com.leksin.backend.dto.response.ParentRegisterResponse
import com.leksin.backend.dto.response.ParentResponse
import com.leksin.backend.entity.Parent
import com.leksin.backend.entity.Role
import com.leksin.backend.entity.toParentResponse
import com.leksin.backend.exception.DuplicateEmailException
import com.leksin.backend.exception.DuplicateUsernameException
import com.leksin.backend.exception.InvalidCredentialException
import com.leksin.backend.exception.ParentNotFoundException
import com.leksin.backend.otp.OtpSubject
import com.leksin.backend.otp.OtpThrottleService
import com.leksin.backend.repository.ChildRepository
import com.leksin.backend.repository.ParentRepository
import com.leksin.backend.security.JwtService
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class ParentService(
    private val parentRepository: ParentRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtService: JwtService,
    private val parentOtpService: ParentOtpService,
    private val pendingRegistrationService: PendingRegistrationService,
    private val pendingRegistrationPolicy: PendingRegistrationPolicy,
    private val childRepository: ChildRepository,
    private val otpThrottleService: OtpThrottleService,
) {

    @Transactional
    fun register(request: ParentRegisterRequest): ParentRegisterResponse {
        val username = request.username.trim()
        val email = request.email.normalizedEmail()

        pendingRegistrationService.releaseExpiredHolding(username, email)

        if (parentRepository.existsByUsername(username)) {
            throw DuplicateUsernameException()
        }

        if (parentRepository.existsByEmail(email)) {
            throw DuplicateEmailException()
        }

        val parent = Parent(
            username = username,
            password = passwordEncoder.encode(request.password),
            email = email,
            emailVerified = false,
        )

        val savedParent = parentRepository.save(parent)

        val registrationToken = pendingRegistrationService.open(savedParent)
        val otpStatus = parentOtpService.sendInitialOtp(savedParent)

        return ParentRegisterResponse(
            id = savedParent.id!!,
            username = savedParent.username,
            email = savedParent.email,
            registrationToken = registrationToken,
            registrationTokenExpiresIn = pendingRegistrationPolicy.tokenLifetime.seconds,
            otp = otpStatus,
        )
    }

    fun login(request: ParentLoginRequest): AuthResponse {
        val parent = parentRepository.findByUsername(request.username)
            ?: throw InvalidCredentialException(
                "Invalid username or password"
            )

        if (!passwordEncoder.matches(request.password, parent.password)) {
            throw InvalidCredentialException(
                "Invalid username or password"
            )
        }

        if (!parent.emailVerified) {
            throw InvalidCredentialException(
                "Invalid username or password"
            )
        }

        val parentId = parent.id!!

        return AuthResponse(
            userId = parentId,
            username = parent.username,
            role = Role.PARENT.name,
            accessToken = jwtService.generateToken(
                parentId,
                Role.PARENT,
            ),
            expiresIn = jwtService.expirationSeconds,
        )
    }

    fun findByUsername(username: String): ParentResponse {
        val parent = parentRepository.findByUsername(username)
            ?: throw ParentNotFoundException(username)

        return parent.toParentResponse()
    }

    @Transactional
    fun updateProfile(
        parentId: UUID,
        request: ParentProfileUpdateRequest,
    ): ParentResponse {
        val parent = parentRepository.findByIdForUpdate(parentId)
            ?: throw ParentNotFoundException()

        request.username?.let {
            changeUsername(parent, parentId, it)
        }

        request.email?.let {
            changeEmail(parent, it)
        }

        return parent.toParentResponse()
    }

    private fun changeUsername(
        parent: Parent,
        parentId: UUID,
        username: String,
    ) {
        if (username == parent.username) return

        if (parentRepository.existsByUsernameAndIdNot(username, parentId)) {
            throw DuplicateUsernameException()
        }

        transferOtpThrottles(parentId, oldUsername = parent.username, newUsername = username)
        parent.username = username
    }

    private fun transferOtpThrottles(
        parentId: UUID,
        oldUsername: String,
        newUsername: String,
    ) {
        otpThrottleService.transfer(
            from = OtpSubject.parent(oldUsername),
            to = OtpSubject.parent(newUsername),
        )
        childRepository.findAllByParentId(parentId).forEach {
            otpThrottleService.transfer(
                from = OtpSubject.child(oldUsername, it.nickname),
                to = OtpSubject.child(newUsername, it.nickname),
            )
        }
    }

    private fun changeEmail(
        parent: Parent,
        email: String,
    ) {
        val normalizedEmail = email.normalizedEmail()

        if (normalizedEmail == parent.email) return

        if (parentRepository.existsByEmail(normalizedEmail)) {
            throw DuplicateEmailException()
        }

        parent.email = normalizedEmail
        parent.emailVerified = false

        parentOtpService.invalidateActiveOtp(parent)
        parentOtpService.sendReplacementOtp(parent)
    }
}
