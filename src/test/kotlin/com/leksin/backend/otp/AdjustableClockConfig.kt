package com.leksin.backend.otp

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary

@TestConfiguration
class AdjustableClockConfig {
    @Bean
    @Primary
    fun adjustableClock(): AdjustableClock = AdjustableClock()
}
