
package com.leksin.backend.otp

import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.whenever
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.springframework.mail.MailSendException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OtpSupportTest {

    private val emailSender = mock<JavaMailSender>()

    private val otpPolicy = OtpPolicy()

    private val support = OtpSupport(
        otpPolicy = otpPolicy,
        emailSender = emailSender,
        senderAddress = "noreply@leksin.my.id",
    )

    // Email tests

    @Test
    fun `sendOtpEmail should send correctly configured email`() {
        support.sendOtpEmail(
            recipient = "parent@example.com",
            subject = "LEKSIN Email Verification",
            text = "Your verification code is 123456.",
        )

        val messageCaptor = argumentCaptor<SimpleMailMessage>()

        verify(emailSender).send(messageCaptor.capture())

        val message = messageCaptor.firstValue

        assertEquals("noreply@leksin.my.id", message.from)
        assertTrue(
            message.to!!.contentEquals(
                arrayOf("parent@example.com"),
            ),
        )
        assertEquals("LEKSIN Email Verification", message.subject)
        assertEquals("Your verification code is 123456.", message.text)
    }

    @Test
    fun `sendOtpEmail should propagate MailException`() {
        val exception = MailSendException("SMTP server unavailable")

        doThrow(exception)
            .whenever(emailSender)
            .send(any<SimpleMailMessage>())

        try {
            support.sendOtpEmail(
                recipient = "parent@example.com",
                subject = "LEKSIN Email Verification",
                text = "Your verification code is 123456.",
            )
            throw AssertionError("Expected MailSendException")
        } catch (actual: MailSendException) {
            assertSame(exception, actual)
        }
    }

    // Expiration tests

    @Test
    fun `expirationMinutes should return policy expiration in minutes`() {
        assertEquals(2L, support.expirationMinutes)
    }
}
