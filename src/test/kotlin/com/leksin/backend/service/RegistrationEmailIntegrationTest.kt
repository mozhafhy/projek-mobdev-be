package com.leksin.backend.service

import com.leksin.backend.dto.request.ChangeRegistrationEmailRequest
import com.leksin.backend.dto.request.ParentOtpVerifyRequest
import com.leksin.backend.dto.request.ParentRegisterRequest
import com.leksin.backend.dto.response.ParentRegisterResponse
import com.leksin.backend.exception.DuplicateEmailException
import com.leksin.backend.exception.InvalidOtpException
import com.leksin.backend.exception.InvalidRegistrationTokenException
import com.leksin.backend.exception.OtpThrottledException
import com.leksin.backend.otp.AdjustableClock
import com.leksin.backend.otp.AdjustableClockConfig
import com.leksin.backend.otp.OtpPolicy
import com.leksin.backend.repository.ParentRepository
import com.leksin.backend.repository.PendingRegistrationRepository
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.timeout
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AdjustableClockConfig::class)
class RegistrationEmailIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var parentService: ParentService

    @Autowired
    private lateinit var parentOtpService: ParentOtpService

    @Autowired
    private lateinit var registrationEmailService: RegistrationEmailService

    @Autowired
    private lateinit var pendingRegistrationService: PendingRegistrationService

    @Autowired
    private lateinit var parentRepository: ParentRepository

    @Autowired
    private lateinit var pendingRegistrationRepository: PendingRegistrationRepository

    @MockitoBean
    private lateinit var emailSender: JavaMailSender

    @Autowired
    private lateinit var clock: AdjustableClock

    @Autowired
    private lateinit var otpPolicy: OtpPolicy

    @Test
    fun `new email receives the only usable code and verification closes the registration`() {
        val parent = register("fix01")
        val oldCode = sentMessages(count = 1).last().code()

        changeEmail(parent, "fix01-correct@example.com")

        val newMessage = sentMessages(count = 2).last()
        assertEquals("fix01-correct@example.com", newMessage.to!!.single())
        if (oldCode != newMessage.code()) {
            assertFailsWith<InvalidOtpException> { verifyOtp(parent, oldCode) }
        }
        verifyOtp(parent, newMessage.code())
        assertNull(pendingRegistrationRepository.findByParentId(parent.id))
        assertFailsWith<InvalidRegistrationTokenException> {
            changeEmail(parent, "fix01-other@example.com")
        }
    }

    @Test
    fun `email owned by another account is rejected`() {
        val owner = register("owner01")
        val parent = register("intruder01")

        assertFailsWith<DuplicateEmailException> { changeEmail(parent, owner.email) }

        assertEquals(parent.email, storedEmail(parent))
        sentMessages(count = 2)
    }

    @Test
    fun `change is rolled back when no code can be issued`() {
        val parent = register("quota01")
        repeat(otpPolicy.maxDailyRequests - 1) {
            clock.advance(otpPolicy.expiration)
            parentOtpService.requestOtp(parent.username)
        }

        assertFailsWith<OtpThrottledException> {
            changeEmail(parent, "quota01-correct@example.com")
        }

        assertEquals(parent.email, storedEmail(parent))
        assertEquals(0, pendingRegistrationRepository.findByParentId(parent.id)!!.emailChangeCount)
        sentMessages(count = otpPolicy.maxDailyRequests)
    }

    @Test
    fun `expired token cannot change the email`() {
        val parent = register("stale01")
        updateRegistration(parent) { it.tokenExpiresAt = Instant.EPOCH }

        assertFailsWith<InvalidRegistrationTokenException> {
            changeEmail(parent, "stale01-correct@example.com")
        }
        sentMessages(count = 1)
    }

    @Test
    fun `cleanup removes only expired registrations`() {
        val expired = register("expired01")
        val active = register("active01")
        updateRegistration(expired) { it.expiresAt = Instant.EPOCH }

        pendingRegistrationService.purgeExpired()

        assertNull(parentRepository.findByUsername(expired.username))
        assertNotNull(parentRepository.findByUsername(active.username))
        sentMessages(count = 2)
    }

    @Test
    fun `expired registration releases its username and email immediately`() {
        val expired = register("reuse01")
        updateRegistration(expired) { it.expiresAt = Instant.EPOCH }

        val replacement = register("reuse01")

        assertEquals(replacement.id, parentRepository.findByUsername("reuse01")!!.id)
        sentMessages(count = 2)
    }

    @Test
    fun `endpoint is public and rejects an unknown token`() {
        mockMvc.perform(
            post("/api/parent/auth/change-registration-email")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"registrationToken":"unknown","newEmail":"a@example.com"}""")
        )
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("Expired or invalid registration token"))
    }

    @Test
    fun `resend during cooldown returns 429 with state and Retry-After`() {
        val parent = register("cooldown01")

        mockMvc.perform(
            post("/api/parent/auth/request-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"username":"${parent.username}"}""")
        )
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "120"))
            .andExpect(jsonPath("$.code").value("OTP_RESEND_COOLDOWN"))
            .andExpect(jsonPath("$.otp.resendAvailableInSeconds").value(120))
    }

    private fun register(username: String): ParentRegisterResponse =
        parentService.register(
            ParentRegisterRequest(
                username = username,
                password = "password123",
                email = "$username@example.com",
            )
        )

    private fun changeEmail(parent: ParentRegisterResponse, newEmail: String) {
        registrationEmailService.changeEmail(
            ChangeRegistrationEmailRequest(parent.registrationToken, newEmail)
        )
    }

    private fun verifyOtp(parent: ParentRegisterResponse, code: String) {
        parentOtpService.verifyOtp(ParentOtpVerifyRequest(parent.username, code))
    }

    private fun updateRegistration(
        parent: ParentRegisterResponse,
        change: (com.leksin.backend.entity.PendingRegistration) -> Unit,
    ) {
        val registration = pendingRegistrationRepository.findByParentId(parent.id)!!
        change(registration)
        pendingRegistrationRepository.save(registration)
    }

    private fun storedEmail(parent: ParentRegisterResponse): String =
        parentRepository.findByUsername(parent.username)!!.email

    private fun sentMessages(count: Int): List<SimpleMailMessage> {
        val messages = argumentCaptor<SimpleMailMessage>()
        verify(emailSender, timeout(2_000).times(count)).send(messages.capture())
        return messages.allValues
    }

    private fun SimpleMailMessage.code(): String = Regex("\\d{6}").find(text!!)!!.value
}
