package com.leksin.backend.service

import com.leksin.backend.entity.Parent
import com.leksin.backend.entity.PendingRegistration
import com.leksin.backend.repository.ParentOtpRepository
import com.leksin.backend.repository.ParentRepository
import com.leksin.backend.repository.PendingRegistrationRepository
import com.leksin.backend.security.RegistrationTokenCodec
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** Locks the parent row before touching its registration to serialize every state change. */
@Service
@Transactional
class PendingRegistrationService(
    private val pendingRegistrationRepository: PendingRegistrationRepository,
    private val parentRepository: ParentRepository,
    private val parentOtpRepository: ParentOtpRepository,
    private val tokenCodec: RegistrationTokenCodec,
    private val policy: PendingRegistrationPolicy,
    private val clock: Clock,
) {

    fun open(parent: Parent): String {
        val token = tokenCodec.generate()
        val now = clock.instant()

        pendingRegistrationRepository.save(
            PendingRegistration(
                parent = parent,
                tokenHash = tokenCodec.hash(token),
                tokenExpiresAt = now.plus(policy.tokenLifetime),
                expiresAt = now.plus(policy.accountLifetime),
            )
        )

        return token
    }

    fun lockByToken(token: String): PendingRegistration? {
        val tokenHash = tokenCodec.hash(token)
        val parentId = pendingRegistrationRepository.findParentIdByTokenHash(tokenHash)
            ?: return null
        parentRepository.findByIdForUpdate(parentId) ?: return null

        return pendingRegistrationRepository.findByParentId(parentId)
            ?.takeIf { it.tokenExpiresAt.isAfter(clock.instant()) }
    }

    fun close(parent: Parent) {
        pendingRegistrationRepository.findByParentId(parent.id!!)
            ?.let(pendingRegistrationRepository::delete)
    }

    fun releaseExpiredHolding(username: String, email: String) {
        pendingRegistrationRepository
            .findExpiredParentIdsHolding(username, email, clock.instant())
            .forEach(::deleteIfStillExpired)
    }

    fun purgeExpired() {
        pendingRegistrationRepository
            .findExpiredParentIds(clock.instant())
            .forEach(::deleteIfStillExpired)
    }

    private fun deleteIfStillExpired(parentId: UUID) {
        val parent = parentRepository.findByIdForUpdate(parentId) ?: return
        val registration = pendingRegistrationRepository.findByParentId(parentId) ?: return
        if (registration.expiresAt.isAfter(clock.instant())) return

        parentOtpRepository.deleteAllByParentId(parentId)
        pendingRegistrationRepository.delete(registration)
        parentRepository.delete(parent)
        // Frees the unique username and email before a replacement row is inserted.
        parentRepository.flush()
    }
}
