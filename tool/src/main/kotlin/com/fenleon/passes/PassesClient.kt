package com.fenleon.passes

/** A pass as stored: a name, shared details, and stacked codes. */
typealias Pass = StoredPass

/** One barcode of a pass. */
typealias Code = StoredCode

/**
 * The single-module (2026-08-18) data facade: storage + barcode rendering now
 * live in-process (PassRepository + BarcodeRenderer), replacing the old
 * companion RPC. The public API is unchanged so the screens didn't move; the
 * methods are still suspend to match their call sites.
 */
object PassesClient {

    suspend fun getPasses(): List<Pass> =
        PassRepository.displayOrder()

    /** Creates a new pass with its first code. */
    suspend fun addPass(
        name: String,
        data: String,
        rawData: String?,
        type: String,
        typed: Boolean = false,
        symbol: StoredSymbol? = null,
        totp: Totp? = null,
    ): Pass? =
        PassRepository.add(name, data, rawData, type, typed, symbol, totp)

    /** Stacks another code under an existing pass (the code fullscreen's "+"). */
    suspend fun addCode(
        passId: String,
        data: String,
        rawData: String?,
        type: String,
        typed: Boolean = false,
        symbol: StoredSymbol? = null,
        totp: Totp? = null,
    ): Boolean {
        PassRepository.addCode(passId, data, rawData, type, typed, symbol, totp)
        return true
    }

    suspend fun updatePass(
        passId: String,
        name: String,
        issuer: String? = null,
        date: String? = null,
        endDate: String? = null,
        startTime: String? = null,
        endTime: String? = null,
        location: String? = null,
        notes: String? = null,
    ): Boolean {
        PassRepository.update(passId, name, issuer, date, endDate, startTime, endTime, location, notes)
        return true
    }

    /** Deletes one stacked code from its pass (the last code removes the pass). */
    suspend fun deleteCode(codeId: String) {
        PassRepository.deleteCode(codeId)
    }

    /** A code's barcode as PNG bytes (rendered in-process at [width] px). A
     *  rotating (TOTP) code renders the payload for the current time step as
     *  a QR — recomputed on every call. */
    suspend fun barcodePng(codeId: String, width: Int = 960): ByteArray? {
        val code = PassRepository.codeFor(codeId) ?: return null
        val totp = code.totp
        if (totp != null) {
            val payload = totpCode(totp, System.currentTimeMillis() / 1000) ?: return null
            return BarcodeRenderer.renderPng("qr", payload, null, width)
        }
        return BarcodeRenderer.renderPng(code.type, code.data, code.rawData, width, code.symbol)
    }
}
