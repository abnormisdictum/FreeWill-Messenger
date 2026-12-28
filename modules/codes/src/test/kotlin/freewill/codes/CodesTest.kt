package freewill.codes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodesTest {
    private val codes = Codes()

    @Test fun `finds the code and nothing else`() {
        mapOf(
            "Your login code is 482107. Never share it." to "482107", "482-107 is your verification code" to "482107", "G-482107 is your Google verification code." to "G-482107",
            "123456 is your OTP for a payment of Rs. 25000 on card 4411. Valid for 10 min." to "123456", "Use code X7K2P9 to sign in" to "X7K2P9", "Din kod är 5512" to "5512",
            "Your one-time code: 0042. Call 08-123 45 67 with questions." to "0042", "Tu código es 918273" to "918273",
        ).forEach { (text, code) -> assertEquals(text, code, codes.find(text)) }
    }

    @Test fun `finds none where there is none`() = listOf(
        "Dinner on Thursday, half past six?", "Call me on 0701234567", "See you 2026", "The gate was 1250 kr", "Your parcel 12345678 is here", "The code word is love",
    ).forEach { assertNull(it, codes.find(it)) }

    @Test fun `keeps what signs someone in from the launcher`() {
        listOf("Your code is 482107", "Your new password is hunter", "Tap this sign-in link to go on: example.org/x", "Reset your password here").forEach { assertTrue(it, codes.isSecret(it)) }
        assertFalse(codes.isSecret("Are we still on for Thursday?"))
    }
}
