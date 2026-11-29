package com.leksin.backend.repository

import com.leksin.backend.entity.OtpThrottle
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant

interface OtpThrottleRepository : JpaRepository<OtpThrottle, String> {

    /** Lets concurrent first requests for one subject converge on a single lockable row. */
    @Modifying
    @Query(
        value = """
            insert into otp_throttles (subject_key, attempts_remaining, last_issued_at)
            values (:subjectKey, 0, :neverIssued)
            on conflict do nothing
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("subjectKey") subjectKey: String,
        @Param("neverIssued") neverIssued: Instant,
    )

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from OtpThrottle t where t.subjectKey = :subjectKey")
    fun findForUpdate(@Param("subjectKey") subjectKey: String): OtpThrottle?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from OtpThrottle t where t.lastIssuedAt <= :cutoff")
    fun findStaleForUpdate(@Param("cutoff") cutoff: Instant): List<OtpThrottle>
}
