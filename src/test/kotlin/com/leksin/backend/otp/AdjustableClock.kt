package com.leksin.backend.otp

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class AdjustableClock : Clock() {
    /** Whole seconds survive the database round trip without rounding. */
    private var now: Instant = Instant.now().truncatedTo(ChronoUnit.SECONDS)

    fun advance(duration: Duration) {
        now = now.plus(duration)
    }

    override fun instant(): Instant = now

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this
}
