package com.fenleon.passes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Host-side coverage of the rotating-code math: RFC 6238 Appendix B test
 * vectors for SHA1/SHA256/SHA512 (8 digits), plus otpauth:// URI parsing.
 */
class OtpTest {

    private val sha1 = Totp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", digits = 8)
    private val sha256 = Totp(
        "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA",
        digits = 8,
        algorithm = "SHA256",
    )
    private val sha512 = Totp(
        "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" +
            "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA",
        digits = 8,
        algorithm = "SHA512",
    )

    @Test
    fun rfc6238Vectors() {
        assertEquals("94287082", totpCode(sha1, 59))
        assertEquals("07081804", totpCode(sha1, 1111111109))
        assertEquals("14050471", totpCode(sha1, 1111111111))
        assertEquals("89005924", totpCode(sha1, 1234567890))
        assertEquals("69279037", totpCode(sha1, 2000000000))
        assertEquals("65353130", totpCode(sha1, 20000000000))

        assertEquals("46119246", totpCode(sha256, 59))
        assertEquals("68084774", totpCode(sha256, 1111111109))
        assertEquals("67062674", totpCode(sha256, 1111111111))
        assertEquals("91819424", totpCode(sha256, 1234567890))
        assertEquals("90698825", totpCode(sha256, 2000000000))
        assertEquals("77737706", totpCode(sha256, 20000000000))

        assertEquals("90693936", totpCode(sha512, 59))
        assertEquals("25091201", totpCode(sha512, 1111111109))
        assertEquals("99943326", totpCode(sha512, 1111111111))
        assertEquals("93441116", totpCode(sha512, 1234567890))
        assertEquals("38618901", totpCode(sha512, 2000000000))
        assertEquals("47863826", totpCode(sha512, 20000000000))
    }

    @Test
    fun sixDigitsIsTheTruncatedEightDigitVector() {
        assertEquals("287082", totpCode(sha1.copy(digits = 6), 59))
    }

    @Test
    fun badParametersReturnNull() {
        assertNull(totpCode(sha1.copy(secret = "not base32!"), 59))
        assertNull(totpCode(sha1.copy(algorithm = "MD5"), 59))
        assertNull(totpCode(sha1.copy(period = 0), 59))
    }

    @Test
    fun parsesStandardOtpauthUri() {
        val parsed = assertNotNull(
            parseOtpAuth(
                "otpauth://totp/ACME%20Co:alice%40example.com" +
                    "?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" +
                    "&issuer=ACME%20Co&period=60&digits=8&algorithm=SHA256",
            ),
        )
        assertEquals("ACME Co:alice@example.com", parsed.label)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", parsed.totp.secret)
        assertEquals(60, parsed.totp.period)
        assertEquals(8, parsed.totp.digits)
        assertEquals("SHA256", parsed.totp.algorithm)
    }

    @Test
    fun issuerPrefixesBareLabelAndIsUsedWhenLabelEmpty() {
        val bare = assertNotNull(parseOtpAuth("otpauth://totp/alice?secret=JBSWY3DPEHPK3PXP&issuer=Example"))
        assertEquals("Example: alice", bare.label)
        val empty = assertNotNull(parseOtpAuth("otpauth://totp/?secret=JBSWY3DPEHPK3PXP&issuer=Example"))
        assertEquals("Example", empty.label)
    }

    @Test
    fun rejectsNonTotpAndMissingSecrets() {
        assertNull(parseOtpAuth("https://example.com/ticket"))
        assertNull(parseOtpAuth("otpauth://hotp/alice?secret=JBSWY3DPEHPK3PXP&counter=0"))
        assertNull(parseOtpAuth("otpauth://totp/alice?issuer=Example"))
        assertNull(parseOtpAuth("otpauth://totp/alice?secret="))
    }

    @Test
    fun base32DecodeIgnoresCaseSpacesAndPadding() {
        val decoded = base32Decode("jbsw y3dp ehpk 3pxp====")
        assertNotNull(decoded)
        assertEquals("Hello!\u00DE\u00AD\u00BE\u00EF", String(decoded, Charsets.ISO_8859_1))
        assertNull(base32Decode("not!base32"))
    }
}
