package com.leksin.backend.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/** Exists only while a newly registered parent has never verified an email. */
@Entity
@Table(
    name = "pending_registrations",
    indexes = [Index(name = "idx_pending_registrations_expires_at", columnList = "expires_at")],
)
class PendingRegistration(
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parent_id", nullable = false, unique = true)
    var parent: Parent,

    @Column(nullable = false, unique = true, length = 64)
    var tokenHash: String,

    @Column(nullable = false)
    var tokenExpiresAt: Instant,

    @Column(name = "expires_at", nullable = false)
    var expiresAt: Instant,

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,
) {
    var emailChangeCount: Int = 0
}
