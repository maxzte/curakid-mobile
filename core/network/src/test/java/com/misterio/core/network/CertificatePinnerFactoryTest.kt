package com.misterio.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CertificatePinnerFactoryTest {

    @Test
    fun `blank whitespace or comma-only pinsCsv returns null`() {
        assertNull(CertificatePinnerFactory.create("https://api.curakid.com/", ""))
        assertNull(CertificatePinnerFactory.create("https://api.curakid.com/", "   \t\n  "))
        assertNull(CertificatePinnerFactory.create("https://api.curakid.com/", " , , "))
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
    fun `single valid sha1 pin builds CertificatePinner for baseUrl host`() {
        val pin = "sha1/AAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val pinner = CertificatePinnerFactory.create("https://api.curakid.com:8443/v1/", pin)

        assertNotNull(pinner)
        assertEquals(1, pinner!!.findMatchingPins("api.curakid.com").size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unrecognized prefix sha257 throws IllegalArgumentException`() {
        CertificatePinnerFactory.create(
            "https://api.curakid.com/",
            "sha257/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unrecognized prefix pin-sha256 throws IllegalArgumentException`() {
        CertificatePinnerFactory.create(
            "https://api.curakid.com/",
            "pin-sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pin missing prefix throws IllegalArgumentException`() {
        CertificatePinnerFactory.create(
            "https://api.curakid.com/",
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty hash after prefix throws IllegalArgumentException`() {
        CertificatePinnerFactory.create(
            "https://api.curakid.com/",
            "sha256/,sha1/"
        )
    }
}
