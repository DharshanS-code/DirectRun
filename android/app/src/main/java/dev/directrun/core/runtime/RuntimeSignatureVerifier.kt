package dev.directrun.core.runtime

import dev.directrun.core.crypto.Ed25519
import java.util.Base64

/** Why a package's signature is or is not trusted. */
enum class SignatureTrust {
    VERIFIED,
    UNSIGNED,
    UNSUPPORTED_ALGORITHM,
    MALFORMED,
    UNKNOWN_KEY,
    INVALID_SIGNATURE,
}

data class SignatureVerification(
    val trust: SignatureTrust,
    val keyId: String?,
    val anchorLabel: String?,
    val detail: String,
) {
    val isTrusted: Boolean get() = trust == SignatureTrust.VERIFIED

    /** Short line for the install notice and diagnostics. */
    fun describe(): String = when (trust) {
        SignatureTrust.VERIFIED -> "Verified ed25519 signature (key $keyId)"
        SignatureTrust.UNSIGNED -> "Unsigned"
        SignatureTrust.UNSUPPORTED_ALGORITHM -> "Unsupported signature algorithm"
        SignatureTrust.MALFORMED -> "Malformed signature"
        SignatureTrust.UNKNOWN_KEY -> "Signed by an untrusted key"
        SignatureTrust.INVALID_SIGNATURE -> "Invalid signature"
    }
}

/**
 * Verifies the manifest signature against pinned [TrustAnchor]s. A signature
 * block on its own proves nothing: trust exists only when the named key is one
 * of the anchors compiled into this build and the signature verifies.
 */
object RuntimeSignatureVerifier {
    const val ALGORITHM = "ed25519"
    private const val SIGNATURE_BYTES = 64
    private const val PUBLIC_KEY_BYTES = 32

    fun verify(manifest: RuntimeManifest, anchors: List<TrustAnchor>): SignatureVerification {
        val signature = manifest.signature
            ?: return SignatureVerification(
                trust = SignatureTrust.UNSIGNED,
                keyId = null,
                anchorLabel = null,
                detail = "The manifest has no signature block.",
            )

        if (signature.algorithm != ALGORITHM) {
            return SignatureVerification(
                trust = SignatureTrust.UNSUPPORTED_ALGORITHM,
                keyId = signature.keyId,
                anchorLabel = null,
                detail = "Signature algorithm \"${signature.algorithm}\" is not supported.",
            )
        }

        val keyId = signature.keyId
            ?: return SignatureVerification(
                trust = SignatureTrust.UNKNOWN_KEY,
                keyId = null,
                anchorLabel = null,
                detail = "The signature names no key, so it matches no trust anchor.",
            )

        val anchor = anchors.firstOrNull { it.keyId == keyId }
            ?: return SignatureVerification(
                trust = SignatureTrust.UNKNOWN_KEY,
                keyId = keyId,
                anchorLabel = null,
                detail = "Key $keyId is not a trust anchor in this build.",
            )

        val signatureBytes = try {
            Base64.getDecoder().decode(signature.value)
        } catch (error: IllegalArgumentException) {
            return SignatureVerification(
                trust = SignatureTrust.MALFORMED,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "The signature value is not valid Base64.",
            )
        }
        if (signatureBytes.size != SIGNATURE_BYTES) {
            return SignatureVerification(
                trust = SignatureTrust.MALFORMED,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "The signature must decode to $SIGNATURE_BYTES bytes.",
            )
        }

        val publicKey = try {
            anchor.publicKeyBytes
        } catch (error: IllegalArgumentException) {
            return SignatureVerification(
                trust = SignatureTrust.MALFORMED,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "The pinned public key for $keyId is malformed.",
            )
        }
        if (publicKey.size != PUBLIC_KEY_BYTES) {
            return SignatureVerification(
                trust = SignatureTrust.MALFORMED,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "The pinned public key for $keyId has the wrong size.",
            )
        }

        val payload = SignaturePayload.build(manifest)
        return if (Ed25519.verify(publicKey, payload, signatureBytes)) {
            SignatureVerification(
                trust = SignatureTrust.VERIFIED,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "Verified with ${anchor.label}.",
            )
        } else {
            SignatureVerification(
                trust = SignatureTrust.INVALID_SIGNATURE,
                keyId = keyId,
                anchorLabel = anchor.label,
                detail = "The signature does not match the manifest or the pinned key.",
            )
        }
    }
}
