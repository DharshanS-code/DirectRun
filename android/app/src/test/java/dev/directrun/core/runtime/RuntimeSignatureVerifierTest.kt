package dev.directrun.core.runtime

import com.google.gson.JsonParser
import dev.directrun.core.crypto.Ed25519
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class RuntimeSignatureVerifierTest {
    private val fixture = loadFixture()
    private val devManifest = parse(fixture.devSignedManifest)
    private val releaseManifest = parse(fixture.releaseSignedManifest)

    @Test
    fun `kotlin payload matches the python signer byte for byte`() {
        assertEquals(
            fixture.payloadHex,
            SignaturePayload.build(devManifest).toHex(),
        )
    }

    @Test
    fun `patched byte fails Ed25519 verification`() {
        val payload = SignaturePayload.build(devManifest)
        payload[payload.size - 1] = (payload[payload.size - 1].toInt() xor 1).toByte()
        val signature = Base64.getDecoder().decode(devManifest.signature!!.value)
        assertFalse(
            Ed25519.verify(
                Base64.getDecoder().decode(fixture.devPublicKeyBase64),
                payload,
                signature,
            ),
        )
    }

    @Test
    fun `release fixture verifies only with release anchors`() {
        val verification = RuntimeSignatureVerifier.verify(
            releaseManifest,
            DirectRunTrustAnchors.forBuild(debug = false),
        )
        assertEquals(SignatureTrust.VERIFIED, verification.trust)
        assertTrue(verification.isTrusted)
        assertEquals("directrun-release-2026-12", verification.keyId)
    }

    @Test
    fun `debug fixture is trusted by debug builds`() {
        val verification = RuntimeSignatureVerifier.verify(
            devManifest,
            DirectRunTrustAnchors.forBuild(debug = true),
        )
        assertEquals(SignatureTrust.VERIFIED, verification.trust)
        assertEquals("directrun-dev-test-2026-12", verification.keyId)
    }

    @Test
    fun `release anchors reject a dev signed package`() {
        val verification = RuntimeSignatureVerifier.verify(
            devManifest,
            DirectRunTrustAnchors.forBuild(debug = false),
        )
        assertEquals(SignatureTrust.UNKNOWN_KEY, verification.trust)
        assertFalse(verification.isTrusted)
    }

    @Test
    fun `release anchor list never contains the development key`() {
        assertTrue(
            DirectRunTrustAnchors.release.none {
                it.keyId == "directrun-dev-test-2026-12"
            },
        )
        assertEquals(1, DirectRunTrustAnchors.forBuild(debug = false).size)
        assertEquals(2, DirectRunTrustAnchors.forBuild(debug = true).size)
    }

    @Test
    fun `unsigned manifest is not trusted`() {
        val verification = RuntimeSignatureVerifier.verify(
            devManifest.copy(signature = null),
            DirectRunTrustAnchors.forBuild(debug = true),
        )
        assertEquals(SignatureTrust.UNSIGNED, verification.trust)
        assertFalse(verification.isTrusted)
    }

    @Test
    fun `unknown key is not trusted`() {
        val signature = devManifest.signature!!.copy(keyId = "some-other-key")
        val verification = RuntimeSignatureVerifier.verify(
            devManifest.copy(signature = signature),
            DirectRunTrustAnchors.forBuild(debug = true),
        )
        assertEquals(SignatureTrust.UNKNOWN_KEY, verification.trust)
    }

    @Test
    fun `unsupported algorithm is not trusted`() {
        val signature = devManifest.signature!!.copy(algorithm = "rsa-pss")
        val verification = RuntimeSignatureVerifier.verify(
            devManifest.copy(signature = signature),
            DirectRunTrustAnchors.forBuild(debug = true),
        )
        assertEquals(SignatureTrust.UNSUPPORTED_ALGORITHM, verification.trust)
    }

    @Test
    fun `malformed base64 and wrong lengths are rejected`() {
        val notBase64 = devManifest.copy(
            signature = devManifest.signature!!.copy(value = "not base64!!"),
        )
        assertEquals(
            SignatureTrust.MALFORMED,
            RuntimeSignatureVerifier.verify(
                notBase64,
                DirectRunTrustAnchors.forBuild(debug = true),
            ).trust,
        )

        val shortValue = Base64.getEncoder().encodeToString(ByteArray(32))
        val wrongLength = devManifest.copy(
            signature = devManifest.signature!!.copy(value = shortValue),
        )
        assertEquals(
            SignatureTrust.MALFORMED,
            RuntimeSignatureVerifier.verify(
                wrongLength,
                DirectRunTrustAnchors.forBuild(debug = true),
            ).trust,
        )
    }

    @Test
    fun `a changed manifest invalidates the signature`() {
        val changed = devManifest.copy(version = "1.2.4")
        val verification = RuntimeSignatureVerifier.verify(
            changed,
            DirectRunTrustAnchors.forBuild(debug = true),
        )
        assertEquals(SignatureTrust.INVALID_SIGNATURE, verification.trust)
    }

    @Test
    fun `every signed field is covered`() {
        val changes = listOf(
            devManifest.copy(name = "Other"),
            devManifest.copy(architecture = "x86_64"),
            devManifest.copy(minAndroidSdk = 27),
            devManifest.copy(publisher = "Other"),
            devManifest.copy(notes = null),
            devManifest.copy(components = devManifest.components.reversed()),
            devManifest.copy(dependencies = emptyList()),
        )
        for (changed in changes) {
            assertEquals(
                "manifest change was not detected: $changed",
                SignatureTrust.INVALID_SIGNATURE,
                RuntimeSignatureVerifier.verify(
                    changed,
                    DirectRunTrustAnchors.forBuild(debug = true),
                ).trust,
            )
        }
    }

    @Test
    fun `anchor keys are well formed`() {
        for (anchor in DirectRunTrustAnchors.release + DirectRunTrustAnchors.development) {
            assertEquals(32, anchor.publicKeyBytes.size)
            assertNotNull(anchor.label)
        }
    }

    private fun parse(node: com.google.gson.JsonObject): RuntimeManifest {
        val result = RuntimeManifestParser.parse(node.toString())
        return when (result) {
            is ManifestResult.Valid -> result.manifest
            is ManifestResult.Invalid -> throw AssertionError(result.message)
        }
    }

    private fun loadFixture(): Fixture {
        val text = javaClass.getResource("/signature-fixtures.json")?.readText()
            ?: throw AssertionError("signature-fixtures.json is missing")
        val root = JsonParser.parseString(text).asJsonObject
        return Fixture(
            devPublicKeyBase64 = root.get("devPublicKeyBase64").asString,
            releasePublicKeyBase64 = root.get("releasePublicKeyBase64").asString,
            payloadHex = root.get("payloadHex").asString,
            devSignedManifest = root.getAsJsonObject("devSignedManifest"),
            releaseSignedManifest = root.getAsJsonObject("releaseSignedManifest"),
        )
    }

    private data class Fixture(
        val devPublicKeyBase64: String,
        val releasePublicKeyBase64: String,
        val payloadHex: String,
        val devSignedManifest: com.google.gson.JsonObject,
        val releaseSignedManifest: com.google.gson.JsonObject,
    )

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
