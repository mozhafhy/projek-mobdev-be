package com.leksin.backend.config

import com.leksin.backend.otp.OtpThrottleService
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class OtpThrottleCleaner(
    private val throttleService: OtpThrottleService,
) {
    @Scheduled(fixedDelayString = "PT1H")
    fun purgeStale() {
        throttleService.purgeStale()
    }
}
