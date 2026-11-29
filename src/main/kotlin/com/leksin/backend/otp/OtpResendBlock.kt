package com.leksin.backend.otp

enum class OtpResendBlock(
    val errorCode: String,
    val message: String,
) {
    COOLDOWN("OTP_RESEND_COOLDOWN", "The previous OTP has not expired yet"),
    DAILY_LIMIT("OTP_DAILY_LIMIT", "The OTP limit for the last 24 hours has been reached"),
}
