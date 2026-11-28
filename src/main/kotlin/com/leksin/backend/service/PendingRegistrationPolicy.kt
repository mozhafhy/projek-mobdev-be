package com.leksin.backend.service

import org.springframework.stereotype.Component
import java.time.Duration

@Component
class PendingRegistrationPolicy {
    val tokenLifetime: Duration = Duration.ofMinutes(30)
    val accountLifetime: Duration = Duration.ofHours(24)
    val maxEmailChanges: Int = 3
}
