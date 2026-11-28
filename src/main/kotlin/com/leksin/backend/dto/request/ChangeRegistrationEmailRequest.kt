package com.leksin.backend.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

@Schema(description = "Replaces the email of a registration that has not been verified yet.")
data class ChangeRegistrationEmailRequest(
    @field:NotBlank
    @field:Schema(description = "Token returned by parent registration.")
    val registrationToken: String,

    @field:NotBlank
    @field:Email
    @field:Size(max = 255)
    @field:Schema(description = "Corrected email address.", example = "parent@example.com", format = "email")
    val newEmail: String,
)
