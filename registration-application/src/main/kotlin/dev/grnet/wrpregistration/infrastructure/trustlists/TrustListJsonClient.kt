package dev.grnet.wrpregistration.infrastructure.trustlists

import java.net.URI
import java.time.Duration
import javax.net.ssl.HttpsURLConnection

fun interface TrustListJsonClient {
    fun get(uri: URI): String
}

class HTTPTrustListJsonClient(
    private val timeout: Duration,
    private val maxBytes: Int,
) : TrustListJsonClient {
    init {
        require(timeout.toMillis() in 1..Int.MAX_VALUE.toLong())
        require(maxBytes in 1 until Int.MAX_VALUE)
    }

    override fun get(uri: URI): String {
        require(uri.scheme == "https") { "HTTPS is required" }
        val connection = uri.toURL().openConnection() as HttpsURLConnection

        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeout.toMillis().toInt()
            connection.readTimeout = timeout.toMillis().toInt()
            connection.setRequestProperty("Accept", "application/json")
            check(connection.responseCode == HttpsURLConnection.HTTP_OK) {
                "Trust list Http request failed: ${connection.responseCode}"
            }

            val bytes = connection.getInputStream().use { it.readNBytes(maxBytes + 1) }
            check(bytes.size <= maxBytes) { "Trust list response exceeds size limit" }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }
}
