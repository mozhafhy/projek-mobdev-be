package com.leksin.backend.repository

import com.leksin.backend.entity.PendingRegistration
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant
import java.util.UUID

interface PendingRegistrationRepository : JpaRepository<PendingRegistration, UUID> {

    fun findByParentId(parentId: UUID): PendingRegistration?

    @Query("select r.parent.id from PendingRegistration r where r.tokenHash = :tokenHash")
    fun findParentIdByTokenHash(@Param("tokenHash") tokenHash: String): UUID?

    @Query("select r.parent.id from PendingRegistration r where r.expiresAt <= :now")
    fun findExpiredParentIds(@Param("now") now: Instant): List<UUID>

    @Query(
        """
        select r.parent.id from PendingRegistration r
        where r.expiresAt <= :now
          and (r.parent.username = :username or r.parent.email = :email)
        """
    )
    fun findExpiredParentIdsHolding(
        @Param("username") username: String,
        @Param("email") email: String,
        @Param("now") now: Instant,
    ): List<UUID>
}
