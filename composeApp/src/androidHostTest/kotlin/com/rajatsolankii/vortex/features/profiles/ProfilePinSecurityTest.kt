package com.rajatsolankii.vortex.features.profiles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ProfilePinSecurityTest {
    @Test
    fun maskedPinRoundTripsWithTheRightAnswer() {
        val salt = "abc123"
        for (pin in listOf("0000", "1234", "9876", "5050")) {
            val masked = maskPinWithAnswer(2, salt, "Fluffy", pin)
            assertEquals(pin, unmaskPinWithAnswer(2, salt, "  fluffy ", masked))
        }
    }

    @Test
    fun answerMatchingIgnoresCaseAndSpacing() {
        val salt = "s"
        assertEquals(
            hashSecurityAnswer(1, salt, "New   York"),
            hashSecurityAnswer(1, salt, " new york "),
        )
        assertNotEquals(
            hashSecurityAnswer(1, salt, "new york"),
            hashSecurityAnswer(1, salt, "newyork"),
        )
    }
}
