package com.leksin.backend.otp

import com.leksin.backend.dto.request.ChildCreateRequest
import com.leksin.backend.dto.request.ChildOtpRequest
import com.leksin.backend.dto.request.ParentProfileUpdateRequest
import com.leksin.backend.dto.request.ParentRegisterRequest
import com.leksin.backend.dto.request.ParentOtpVerifyRequest
import com.leksin.backend.exception.InvalidOtpException
import com.leksin.backend.exception.OtpThrottledException
import com.leksin.backend.repository.ParentOtpRepository
import com.leksin.backend.service.ChildOtpService
import com.leksin.backend.service.ChildService
import com.leksin.backend.service.ParentOtpService
import com.leksin.backend.service.ParentService
import org.junit.jupiter.api.Test
import org.mockito.kotlin.after
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

@SpringBootTest
@ActiveProfiles("test")
@Import(AdjustableClockConfig::class)
class OtpDeliveryIntegrationTest {

    @Autowired
    private lateinit var parentService: ParentService

    @Autowired
    private lateinit var parentOtpService: ParentOtpService

    @Autowired
    private lateinit var childService: ChildService

    @Autowired
    private lateinit var childOtpService: ChildOtpService

    @Autowired
    private lateinit var parentOtpRepository: ParentOtpRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @MockitoBean
    private lateinit var emailSender: JavaMailSender

    @Autowired
    private lateinit var clock: AdjustableClock

    @Autowired
    private lateinit var otpPolicy: OtpPolicy

    @Test
    fun `resend before expiry sends no email and stores no OTP`() {
        val parent = parentService.register(registration("limit01"))

        val storedOtps = parentOtpRepository.count()

        assertCooldown { parentOtpService.requestOtp(parent.username) }

        verify(emailSender, after(1_000).times(1)).send(any<SimpleMailMessage>())
        assertEquals(storedOtps, parentOtpRepository.count())
    }

    @Test
    fun `existing and unknown usernames are throttled identically`() {
        val parent = parentService.register(registration("real01"))
        clock.advance(otpPolicy.expiration)

        val unknownFirst = parentOtpService.requestOtp("ghost01")
        val realFirst = parentOtpService.requestOtp(parent.username)

        assertEquals(unknownFirst.copy(dailyRequestsRemaining = 8), realFirst)
        assertEquals(
            assertCooldown { parentOtpService.requestOtp("ghost01") }.otp?.copy(dailyRequestsRemaining = 8),
            assertCooldown { parentOtpService.requestOtp(parent.username) }.otp,
        )
    }

    @Test
    fun `failed attempts are committed for existing and unknown usernames`() {
        val parent = parentService.register(registration("attempt01"))
        parentOtpService.requestOtp("ghost03")

        listOf(parent.username, "ghost03").forEach { username ->
            val remaining = List(2) { wrongAttempt(username).otp.attemptsRemaining }

            assertEquals(listOf(2, 1), remaining)
        }
    }

    @Test
    fun `rolled back transaction sends no email`() {
        TransactionTemplate(transactionManager).executeWithoutResult { status ->
            parentService.register(registration("rollback01"))
            status.setRollbackOnly()
        }

        verify(emailSender, after(1_000).never()).send(any<SimpleMailMessage>())
    }

    @Test
    fun `email change revokes the old OTP even when the request limit is reached`() {
        val parent = parentService.register(registration("change01"))
        assertNotNull(parentOtpRepository.findLatestValidByParentId(parent.id, clock.instant()))
        repeat(otpPolicy.maxDailyRequests - 1) { requestAfterExpiry(parent.username) }

        parentService.updateProfile(
            parent.id,
            ParentProfileUpdateRequest(email = "changed01@example.com"),
        )

        assertEquals(null, parentOtpRepository.findLatestValidByParentId(parent.id, clock.instant()))
        verify(emailSender, after(1_000).times(otpPolicy.maxDailyRequests)).send(any<SimpleMailMessage>())
    }

    @Test
    fun `child cannot request again before the code expires`() {
        val parent = parentService.register(registration("childlimit01"))
        childService.create(parent.id, ChildCreateRequest(nickname = "Bintang"))
        val request = ChildOtpRequest(parent.username, "Bintang")
        childOtpService.requestOtp(request)

        assertCooldown { childOtpService.requestOtp(request) }

        val parentVerificationEmails = 1
        val childLoginEmails = 1
        verify(emailSender, after(1_000).times(parentVerificationEmails + childLoginEmails))
            .send(any<SimpleMailMessage>())
    }

    private fun requestAfterExpiry(username: String) {
        clock.advance(otpPolicy.expiration)
        parentOtpService.requestOtp(username)
    }

    private fun assertCooldown(action: () -> Unit): OtpThrottledException {
        val exception = assertFailsWith<OtpThrottledException> { action() }
        assertEquals(OtpResendBlock.COOLDOWN.errorCode, exception.errorCode)

        return exception
    }

    /** A malformed code can never match the random one. */
    private fun wrongAttempt(username: String): InvalidOtpException =
        assertFailsWith { parentOtpService.verifyOtp(ParentOtpVerifyRequest(username, "wrong!")) }

    private fun registration(username: String) = ParentRegisterRequest(
        username = username,
        password = "password123",
        email = "$username@example.com",
    )
}
