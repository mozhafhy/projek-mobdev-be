package com.leksin.backend.dto.response

import com.leksin.backend.otp.OtpStatus
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Generic response of endpoints that issue an OTP.")
data class OtpRequestResponse(
    @field:Schema(example = "If the account exists, an OTP has been sent")
    val message: String,
    val otp: OtpStatus,
)
