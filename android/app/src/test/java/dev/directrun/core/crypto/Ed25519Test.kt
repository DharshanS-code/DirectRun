package dev.directrun.core.crypto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ed25519Test {
    // RFC 8032 section 7.1, test vectors 1 and 2.
    private data class Vector(
        val seedHex: String,
        val publicHex: String,
        val messageHex: String,
        val signatureHex: String,
    )

    private val vectors = listOf(
        Vector(
            seedHex = "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60",
            publicHex = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            messageHex = "",
            signatureHex = "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        ),
        Vector(
            seedHex = "4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb",
            publicHex = "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c",
            messageHex = "72",
            signatureHex = "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69d" +
                "a085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        ),
    )

    @Test
    fun `verifies rfc 8032 vectors`() {
        for (vector in vectors) {
            assertTrue(
                "vector ${vector.seedHex}",
                Ed25519.verify(
                    vector.publicHex.hexToBytes(),
                    vector.messageHex.hexToBytes(),
                    vector.signatureHex.hexToBytes(),
                ),
            )
        }
    }

    @Test
    fun `rejects a changed message`() {
        val vector = vectors.first()
        assertFalse(
            Ed25519.verify(
                vector.publicHex.hexToBytes(),
                "x".toByteArray(),
                vector.signatureHex.hexToBytes(),
            ),
        )
    }

    @Test
    fun `rejects a changed signature`() {
        val vector = vectors.first()
        val signature = vector.signatureHex.hexToBytes()
        signature[0] = (signature[0].toInt() xor 1).toByte()
        assertFalse(
            Ed25519.verify(
                vector.publicHex.hexToBytes(),
                vector.messageHex.hexToBytes(),
                signature,
            ),
        )
    }

    @Test
    fun `rejects s at or above the group order`() {
        val vector = vectors.first()
        val signature = vector.signatureHex.hexToBytes()
        // 0xFF..FF in the upper half forces s >= L and must be rejected.
        for (index in 32 until 64) signature[index] = 0xFF.toByte()
        assertFalse(
            Ed25519.verify(
                vector.publicHex.hexToBytes(),
                vector.messageHex.hexToBytes(),
                signature,
            ),
        )
    }

    @Test
    fun `rejects wrong sizes`() {
        val vector = vectors.first()
        assertFalse(
            Ed25519.verify(
                ByteArray(31),
                vector.messageHex.hexToBytes(),
                vector.signatureHex.hexToBytes(),
            ),
        )
        assertFalse(
            Ed25519.verify(
                vector.publicHex.hexToBytes(),
                vector.messageHex.hexToBytes(),
                ByteArray(63),
            ),
        )
    }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0)
        return ByteArray(length / 2) { index ->
            substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
