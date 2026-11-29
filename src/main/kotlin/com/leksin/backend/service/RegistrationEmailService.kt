package com.leksin.backend.service

import com.leksin.backend.dto.request.ChangeRegistrationEmailRequest
import com.leksin.backend.entity.Parent
import com.leksin.backend.exception.DuplicateEmailException
import com.leksin.backend.exception.EmailChangeLimitException
import com.leksin.backend.exception.InvalidRegistrationTokenException
import com.leksin.backend.exception.OtpThrottledException
import com.leksin.backend.otp.OtpResendBlock
import com.leksin.backend.otp.OtpStatus
import com.leksin.backend.repository.ParentRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class RegistrationEmailService(
    private val pendingRegistrationService: PendingRegistrationService,
    private val parentRepository: ParentRepository,
    private val parentOtpService: ParentOtpService,
    private val policy: PendingRegistrationPolicy,
) {

    @Transactional
    fun changeEmail(request: ChangeRegistrationEmailRequest): OtpStatus {
        val registration = pendingRegistrationService.lockByToken(request.registrationToken)
            ?: throw InvalidRegistrationTokenException()
        val parent = registration.parent
        if (parent.emailVerified) throw InvalidRegistrationTokenException()

        val newEmail = request.newEmail.normalizedEmail()
        if (newEmail == parent.email) return parentOtpService.currentStatus(parent)
        if (registration.emailChangeCount >= policy.maxEmailChanges) throw EmailChangeLimitException()

        replaceEmail(parent, newEmail)
        registration.emailChangeCount++

        return parentOtpService.currentStatus(parent)
    }

    private fun replaceEmail(parent: Parent, newEmail: String) {
        pendingRegistrationService.releaseExpiredHolding(parent.username, newEmail)
        if (parentRepository.existsByEmail(newEmail)) throw DuplicateEmailException()

        parent.email = newEmail

        // Throwing rolls back the new email, so the account never ends up without a code.
        if (!parentOtpService.sendReplacementOtp(parent)) {
            throw OtpThrottledException(OtpResendBlock.DAILY_LIMIT, parentOtpService.currentStatus(parent))
        }
    }
}
