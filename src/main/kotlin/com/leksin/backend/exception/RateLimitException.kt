package com.leksin.backend.exception

import com.leksin.backend.otp.OtpResendBlock
import com.leksin.backend.otp.OtpStatus

sealed class RateLimitException(
    message: String,
    val errorCode: String,
    val retryAfterSeconds: Long? = null,
    val otp: OtpStatus? = null,
) : DomainException(message)

class OtpThrottledException(
    block: OtpResendBlock,
    status: OtpStatus,
) : RateLimitException(block.message, block.errorCode, status.resendAvailableInSeconds, status)

class IpRateLimitedException(
    retryAfterSeconds: Long,
) : RateLimitException("Too many requests. Try again later", "IP_RATE_LIMIT", retryAfterSeconds)

class EmailChangeLimitException :
    RateLimitException("The email change limit has been reached", "EMAIL_CHANGE_LIMIT")
