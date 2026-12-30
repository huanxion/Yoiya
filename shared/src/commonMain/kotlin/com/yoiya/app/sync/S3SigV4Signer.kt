package com.yoiya.app.sync

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object S3SigV4Signer {
    private const val ALGORITHM = "AWS4-HMAC-SHA256"
    private const val SERVICE = "s3"
    private val AMZ_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val DATE_STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)

    data class SignedHeaders(
        val host: String,
        val amzDate: String,
        val contentSha256: String,
        val authorization: String,
        val canonicalRequest: String,
        val stringToSign: String
    )

    fun sign(
        method: String,
        host: String,
        rawPath: String,
        queryParams: Map<String, String> = emptyMap(),
        accessKey: String,
        secretKey: String,
        region: String,
        payloadHash: String = sha256Hex(ByteArray(0)),
        timestamp: Instant = Instant.now()
    ): SignedHeaders {
        val amzDate = AMZ_DATE_FMT.format(timestamp)
        val dateStamp = DATE_STAMP_FMT.format(timestamp)

        val canonicalUri = encodeCanonicalUri(rawPath)
        val canonicalQuery = buildCanonicalQuery(queryParams)

        val headers = TreeMap<String, String>()
        headers["host"] = host.trim()
        headers["x-amz-content-sha256"] = payloadHash
        headers["x-amz-date"] = amzDate

        val canonicalHeaders = headers.entries.joinToString("\n", postfix = "\n") { "${it.key}:${it.value}" }
        val signedHeadersStr = headers.keys.joinToString(";")

        val canonicalRequest = listOf(
            method.uppercase(),
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeadersStr,
            payloadHash
        ).joinToString("\n")

        val credentialScope = "$dateStamp/$region/$SERVICE/aws4_request"
        val stringToSign = listOf(
            ALGORITHM,
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8))
        ).joinToString("\n")

        val signingKey = deriveSigningKey(secretKey, dateStamp, region, SERVICE)
        val signature = hmacSha256Hex(signingKey, stringToSign)
        val authorization = "$ALGORITHM Credential=$accessKey/$credentialScope, SignedHeaders=$signedHeadersStr, Signature=$signature"

        return SignedHeaders(
            host = host,
            amzDate = amzDate,
            contentSha256 = payloadHash,
            authorization = authorization,
            canonicalRequest = canonicalRequest,
            stringToSign = stringToSign
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return toHex(digest)
    }

    fun buildCanonicalQuery(params: Map<String, String>): String {
        if (params.isEmpty()) return ""
        return params.entries
            .map { rfc3986Encode(it.key) to rfc3986Encode(it.value) }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .joinToString("&") { "${it.first}=${it.second}" }
    }

    fun encodeCanonicalUri(path: String): String {
        val clean = if (path.startsWith("/")) path else "/$path"
        val segments = clean.split("/")
        return segments.joinToString("/") { rfc3986Encode(it) }.ifEmpty { "/" }
    }

    fun rfc3986Encode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val unreserved = (c in 'A'.code..'Z'.code) ||
                (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            if (unreserved) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append("0123456789ABCDEF"[c ushr 4])
                sb.append("0123456789ABCDEF"[c and 0x0F])
            }
        }
        return sb.toString()
    }

    private fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
        val kSecret = "AWS4$secretKey".toByteArray(Charsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, service)
        return hmacSha256(kService, "aws4_request")
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    private fun hmacSha256Hex(key: ByteArray, data: String): String = toHex(hmacSha256(key, data))

    private fun toHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}
