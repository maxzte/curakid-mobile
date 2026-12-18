package com.misterio.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CertificatePinnerFactoryTest {

    @Test
    fun `blank or whitespace pinsCsv returns null`() {
        assertNull(CertificatePinnerFactory.create("https://api.curakid.com/", ""))
        assertNull(CertificatePinnerFactory.create("https://api.curakid.com/", "   \t\n  "))
    }

    @Test
    fun `invalid baseUrl returns null`() {
        assertNull(
            CertificatePinnerFactory.create(
                "not-a-url",
                "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
            )
        )
    }

    @Test
    fun `single valid pin builds CertificatePinner for baseUrl host`() {
        val pin = "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val pinner = CertificatePinnerFactory.create("https://api.curakid.com/", pin)

        assertNotNull(pinner)
        assertEquals(1, pinner!!.findMatchingPins("api.curakid.com").size)
    }

    @Test
    fun `multiple comma-separated pins with whitespace and trailing comma are parsed for host only`() {
        val pinA = "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val pinB = "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
        val pinsCsv = " $pinA , , $pinB , "

        val pinner = CertificatePinnerFactory.create("https://api.curakid.com/", pinsCsv)

        assertNotNull(pinner)
        assertEquals(2, pinner!!.findMatchingPins("api.curakid.com").size)
        assertEquals(0, pinner.findMatchingPins("other.example.com").size)
    }

    @Test
    fun `malformed pins without sha256 or sha1 prefix are ignored`() {
        assertNull(
            CertificatePinnerFactory.create(
                "https://api.curakid.com/",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
            )
        )
        assertNull(
            CertificatePinnerFactory.create(
                "https://api.curakid.com/",
                "sha256/,sha1/"
            )
        )
    }
}
