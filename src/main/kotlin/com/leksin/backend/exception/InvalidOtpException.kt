package com.leksin.backend.exception

import com.leksin.backend.otp.OtpStatus

class InvalidOtpException(
    val otp: OtpStatus,
) : DomainException("Expired or non-existent OTP")
