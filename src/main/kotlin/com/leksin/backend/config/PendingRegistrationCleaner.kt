package com.leksin.backend.config

import com.leksin.backend.service.PendingRegistrationService
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class PendingRegistrationCleaner(
    private val pendingRegistrationService: PendingRegistrationService,
) {
    @Scheduled(fixedDelayString = "PT1H")
    fun purgeExpired() {
        pendingRegistrationService.purgeExpired()
    }
}
