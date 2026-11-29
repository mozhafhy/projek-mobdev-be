package com.leksin.backend.dto.response

import com.leksin.backend.otp.OtpStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "Newly registered parent and the token that can correct its email.")
data class ParentRegisterResponse(
    val id: UUID,
    val username: String,
    val email: String,
    @field:Schema(description = "Secret token for changing the email before verification.")
    val registrationToken: String,
    @field:Schema(description = "Token lifetime in seconds.", example = "1800")
    val registrationTokenExpiresIn: Long,
    val otp: OtpStatus,
)
