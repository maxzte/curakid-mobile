package com.misterio.core.network

import okhttp3.CertificatePinner
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Builds an optional OkHttp [CertificatePinner] from a comma-separated list of SPKI pins.
 */
object CertificatePinnerFactory {

    private val SUPPORTED_PREFIXES = listOf("sha256/", "sha1/")

    /**
     * Parses [pinsCsv] and binds `sha256/` or `sha1/` pins to the host of [baseUrl].
     * Returns `null` when [baseUrl] is invalid or [pinsCsv] contains no non-blank pins.
     * Throws [IllegalArgumentException] if any non-blank pin entry has an unrecognized prefix
     * or empty hash so typos never silently disable TLS pinning.
     */
    fun create(baseUrl: String, pinsCsv: String): CertificatePinner? {
        val host = baseUrl.toHttpUrlOrNull()?.host ?: return null
        val pins = pinsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (pins.isEmpty()) return null

        pins.forEach { pin ->
            val hasValidPrefixAndHash = SUPPORTED_PREFIXES.any { prefix ->
                pin.startsWith(prefix) && pin.length > prefix.length
            }
            require(hasValidPrefixAndHash) {
                "Invalid certificate pin format: expected 'sha256/<hash>' or 'sha1/<hash>'"
            }
        }

        val builder = CertificatePinner.Builder()
        pins.forEach { pin -> builder.add(host, pin) }
        return builder.build()
    }
}
