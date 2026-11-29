package com.leksin.backend.otp

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "OTP state for client counters. Durations are in seconds, rounded up.")
data class OtpStatus(
    @field:Schema(example = "120")
    val expiresInSeconds: Long,
    @field:Schema(description = "Zero means a new code may be requested now.", example = "120")
    val resendAvailableInSeconds: Long,
    @field:Schema(example = "3")
    val attemptsRemaining: Int,
    @field:Schema(description = "Quota left in the rolling 24-hour window.", example = "9")
    val dailyRequestsRemaining: Int,
)
