package dev.directrun.core.crypto

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure JVM Ed25519 verification (RFC 8032). Verification only: signing happens
 * offline in `tools/drp-sign`. Kotlin is used instead of a platform EdDSA API
 * because Android's support for Ed25519 is not reliable at minSdk 26.
 *
 * This is a direct port of `tools/drp-sign/ed25519.py`, which is the reference
 * for the signed payload defined in `docs/signature-scheme.md`.
 */
object Ed25519 {
    private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val L = BigInteger.ONE.shiftLeft(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P))
        .mod(P)
    private val SQRT_M1 = BigInteger.valueOf(2)
        .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)
    private val ZERO = BigInteger.ZERO
    private val ONE = BigInteger.ONE
    private val TWO = BigInteger.valueOf(2)
    private val TWO_D = D.shiftLeft(1).mod(P)
    private val IDENTITY = Point(ZERO, ONE, ONE, ZERO)

    private data class Point(
        val x: BigInteger,
        val y: BigInteger,
        val z: BigInteger,
        val t: BigInteger,
    )

    private val BASE: Point by lazy {
        val gy = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
        val gx = recoverX(gy, false)!!
        Point(gx, gy, ONE, gx.multiply(gy).mod(P))
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false

        val pointA = decompress(publicKey) ?: return false
        val encodedR = signature.copyOfRange(0, 32)
        val s = fromLittleEndian(signature.copyOfRange(32, 64))
        if (s >= L) return false
        val pointR = decompress(encodedR) ?: return false

        val challengeBytes = sha512(encodedR + publicKey + message)
        val challenge = fromLittleEndian(challengeBytes).mod(L)

        val left = multiply(s, BASE)
        val right = add(pointR, multiply(challenge, pointA))
        return compress(left).contentEquals(compress(right))
    }

    private fun recoverX(y: BigInteger, sign: Boolean): BigInteger? {
        if (y >= P) return null
        val ySquared = y.multiply(y).mod(P)
        val xSquared = ySquared.subtract(ONE)
            .multiply(D.multiply(ySquared).add(ONE).modInverse(P))
            .mod(P)
        if (xSquared.signum() == 0) return if (!sign) ZERO else null

        var x = xSquared.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P)
        if (x.multiply(x).subtract(xSquared).mod(P).signum() != 0) {
            x = x.multiply(SQRT_M1).mod(P)
        }
        if (x.multiply(x).subtract(xSquared).mod(P).signum() != 0) return null
        if (x.testBit(0) != sign) x = P.subtract(x)
        return x
    }

    private fun add(p: Point, q: Point): Point {
        val a = p.y.subtract(p.x).multiply(q.y.subtract(q.x)).mod(P)
        val b = p.y.add(p.x).multiply(q.y.add(q.x)).mod(P)
        val c = p.t.multiply(q.t).multiply(TWO_D).mod(P)
        val d = p.z.multiply(q.z).multiply(TWO).mod(P)
        val e = b.subtract(a)
        val f = d.subtract(c)
        val g = d.add(c)
        val h = b.add(a)
        return Point(
            e.multiply(f).mod(P),
            g.multiply(h).mod(P),
            f.multiply(g).mod(P),
            e.multiply(h).mod(P),
        )
    }

    private fun multiply(scalar: BigInteger, point: Point): Point {
        var result = IDENTITY
        var addend = point
        var remaining = scalar
        while (remaining.signum() > 0) {
            if (remaining.testBit(0)) result = add(result, addend)
            addend = add(addend, addend)
            remaining = remaining.shiftRight(1)
        }
        return result
    }

    private fun compress(point: Point): ByteArray {
        val zInverse = point.z.modInverse(P)
        val x = point.x.multiply(zInverse).mod(P)
        val y = point.y.multiply(zInverse).mod(P)
        val encoded = if (x.testBit(0)) y.setBit(255) else y
        return toLittleEndian(encoded)
    }

    private fun decompress(encoded: ByteArray): Point? {
        if (encoded.size != 32) return null
        val value = fromLittleEndian(encoded)
        val sign = value.testBit(255)
        val y = value.clearBit(255)
        val x = recoverX(y, sign) ?: return null
        return Point(x, y, ONE, x.multiply(y).mod(P))
    }

    private fun sha512(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)

    private fun fromLittleEndian(bytes: ByteArray): BigInteger {
        val reversed = ByteArray(bytes.size)
        for (index in bytes.indices) {
            reversed[index] = bytes[bytes.size - 1 - index]
        }
        return BigInteger(1, reversed)
    }

    private fun toLittleEndian(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val output = ByteArray(32)
        for (index in raw.indices) {
            val target = index
            if (target >= 32) break
            output[target] = raw[raw.size - 1 - index]
        }
        return output
    }
}
