package com.leksin.backend.time

import java.time.Duration
import java.time.Instant

fun Instant.secondsUntil(deadline: Instant): Long {
    val remaining = Duration.between(this, deadline)
    if (remaining.isNegative) return 0

    return remaining.plusSeconds(1).minusNanos(1).seconds
}
