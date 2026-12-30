package com.fenleon.passes

import java.io.ByteArrayOutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

/**
 * A rotating (TOTP, RFC 6238) code's parameters — enough to recompute the
 * payload for any point in time while offline. [secret] is the Base32
 * enrollment key; [algorithm] is SHA1, SHA256, or SHA512; [period] is the
 * rotation interval in seconds and [digits] the payload's length.
 */
@Serializable
data class Totp(
    val secret: String,
    val period: Int = 30,
    val digits: Int = 6,
    val algorithm: String = "SHA1",
)

/** A parsed `otpauth://totp/...` enrollment URI: the parameters + a label. */
data class OtpAuth(val totp: Totp, val label: String)

private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

/**
 * Parses an `otpauth://totp/<label>?...&secret=...` provisioning URI (the
 * standard enrollment QR 2FA authenticators read). Returns null for anything
 * else — HOTP (counter-based, not time-rotating), a missing secret, or a
 * malformed URI stay plain barcodes. [OtpAuth.label] is the decoded label
 * (prefixed with the issuer when the label doesn't carry it already) — the
 * default pass name.
 */
fun parseOtpAuth(uri: String): OtpAuth? {
    val trimmed = uri.trim()
    val prefix = "otpauth://totp/"
    if (!trimmed.startsWith(prefix, ignoreCase = true)) return null
    val rest = trimmed.substring(prefix.length)
    val q = rest.indexOf('?')
    val rawLabel = if (q >= 0) rest.substring(0, q) else rest
    val query = if (q >= 0) rest.substring(q + 1) else ""
    val params = query.split('&')
        .filter { it.isNotEmpty() }
        .associate {
            val eq = it.indexOf('=')
            if (eq < 0) it to "" else it.substring(0, eq) to it.substring(eq + 1)
        }
    val secret = params["secret"]
        ?.filterNot { it.isWhitespace() }
        ?.trimEnd('=')
        ?.uppercase()
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    val period = params["period"]?.toIntOrNull()?.takeIf { it > 0 } ?: 30
    val digits = params["digits"]?.toIntOrNull()?.takeIf { it in 6..10 } ?: 6
    val algorithm = when (params["algorithm"]?.uppercase()) {
        "SHA256" -> "SHA256"
        "SHA512" -> "SHA512"
        else -> "SHA1"
    }
    val label = percentDecode(rawLabel).trim()
    val issuer = params["issuer"]?.let(::percentDecode)?.trim().orEmpty()
    val name = when {
        label.isNotEmpty() && issuer.isNotEmpty() && !label.startsWith(issuer, ignoreCase = true) ->
            "$issuer: $label"
        label.isNotEmpty() -> label
        else -> issuer
    }
    return OtpAuth(Totp(secret, period, digits, algorithm), name)
}

/**
 * The TOTP payload for [totp] at [epochSeconds] (RFC 6238): HMAC over the
 * 8-byte big-endian time step, dynamic truncation, [Totp.digits] decimal
 * digits (zero-padded). Returns null when the secret or algorithm is unusable.
 */
fun totpCode(totp: Totp, epochSeconds: Long): String? {
    if (totp.period <= 0 || totp.digits !in 6..10) return null
    val key = base32Decode(totp.secret)?.takeIf { it.isNotEmpty() } ?: return null
    val macName = when (totp.algorithm.uppercase()) {
        "SHA1" -> "HmacSHA1"
        "SHA256" -> "HmacSHA256"
        "SHA512" -> "HmacSHA512"
        else -> return null
    }
    val counter = epochSeconds / totp.period
    val message = ByteArray(8) { i -> (counter ushr (56 - 8 * i)).toByte() }
    val hash = runCatching {
        val mac = Mac.getInstance(macName)
        mac.init(SecretKeySpec(key, macName))
        mac.doFinal(message)
    }.getOrNull() ?: return null
    val offset = hash[hash.lastIndex].toInt() and 0x0F
    if (offset + 3 >= hash.size) return null
    val binary = (((hash[offset].toInt() and 0x7F) shl 24) or
        ((hash[offset + 1].toInt() and 0xFF) shl 16) or
        ((hash[offset + 2].toInt() and 0xFF) shl 8) or
        (hash[offset + 3].toInt() and 0xFF)).toLong()
    var modulus = 1L
    repeat(totp.digits) { modulus *= 10 }
    return (binary % modulus).toString().padStart(totp.digits, '0')
}

/**
 * Decodes an RFC 4648 Base32 string (case-insensitive; spaces, dashes and `=`
 * padding ignored). Returns null when a character isn't in the alphabet.
 */
internal fun base32Decode(input: String): ByteArray? {
    val out = ByteArrayOutputStream()
    var buffer = 0L
    var bits = 0
    for (ch in input) {
        if (ch == ' ' || ch == '=' || ch == '-' || ch == '\n' || ch == '\r' || ch == '\t') continue
        val v = BASE32.indexOf(ch.uppercaseChar())
        if (v < 0) return null
        buffer = (buffer shl 5) or v.toLong()
        bits += 5
        if (bits >= 8) {
            bits -= 8
            out.write(((buffer shr bits) and 0xFF).toInt())
        }
    }
    return out.toByteArray()
}

/** Decodes `%XX` escapes as UTF-8; malformed escapes stay literal. */
private fun percentDecode(s: String): String {
    val out = ByteArrayOutputStream()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '%' && i + 2 < s.length) {
            val hi = s[i + 1].digitToIntOrNull(16)
            val lo = s[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                out.write((hi shl 4) or lo)
                i += 3
                continue
            }
        }
        out.write(c.toString().toByteArray(Charsets.UTF_8))
        i += 1
    }
    return out.toString("UTF-8")
}
