package com.misterio.core.network

import okhttp3.CertificatePinner
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Builds an optional OkHttp [CertificatePinner] from a comma-separated list of SPKI pins.
 */
object CertificatePinnerFactory {

    private val SUPPORTED_PREFIXES = listOf("sha256/", "sha1/")

    /**
     * Parses [pinsCsv] and binds valid `sha256/` or `sha1/` pins to the host of [baseUrl].
     * Returns `null` when [baseUrl] is invalid or no valid pins are configured.
     */
    fun create(baseUrl: String, pinsCsv: String): CertificatePinner? {
        val host = baseUrl.toHttpUrlOrNull()?.host ?: return null
        val pins = pinsCsv
            .split(",")
            .map { it.trim() }
            .filter { pin ->
                SUPPORTED_PREFIXES.any { prefix ->
                    pin.startsWith(prefix) && pin.length > prefix.length
                }
            }

        if (pins.isEmpty()) return null

        return CertificatePinner.Builder()
            .add(host, *pins.toTypedArray())
            .build()
    }
}
