"""Pure-Python Ed25519 (RFC 8032), verification and signing.

This module exists so the DirectRun package signer and its tests have no
third-party dependencies. It is a direct transcription of the RFC 8032
reference algorithm; it is not constant-time and must never be used to sign
inside a hostile process. DirectRun only uses Ed25519 for offline package
signing and on-device verification of a small manifest payload.

The on-device verifier is a separate Kotlin implementation. Any change here
must keep the canonical payload in docs/signature-scheme.md in sync.
"""

import hashlib

P = 2**255 - 19
L = 2**252 + 27742317777372353535851937790883648493
D = (-121665 * pow(121666, P - 2, P)) % P
SQRT_M1 = pow(2, (P - 1) // 4, P)


def _sha512(data: bytes) -> bytes:
    return hashlib.sha512(data).digest()


def _inv(x: int) -> int:
    return pow(x, P - 2, P)


def _recover_x(y: int, sign: int):
    if y >= P:
        return None
    x2 = (y * y - 1) * _inv(D * y * y + 1) % P
    if x2 == 0:
        return 0 if sign == 0 else None
    x = pow(x2, (P + 3) // 8, P)
    if (x * x - x2) % P != 0:
        x = x * SQRT_M1 % P
    if (x * x - x2) % P != 0:
        return None
    if (x & 1) != sign:
        x = P - x
    return x


def _point_add(p, q):
    a = (p[1] - p[0]) * (q[1] - q[0]) % P
    b = (p[1] + p[0]) * (q[1] + q[0]) % P
    c = 2 * p[3] * q[3] * D % P
    d = 2 * p[2] * q[2] % P
    e, f, g, h = b - a, d - c, d + c, b + a
    return (e * f % P, g * h % P, f * g % P, e * h % P)


def _point_mul(s: int, point):
    q = (0, 1, 1, 0)
    p = point
    while s > 0:
        if s & 1:
            q = _point_add(q, p)
        p = _point_add(p, p)
        s >>= 1
    return q


def _point_compress(point) -> bytes:
    zinv = _inv(point[2])
    x = point[0] * zinv % P
    y = point[1] * zinv % P
    return int.to_bytes(y | ((x & 1) << 255), 32, "little")


def _point_decompress(data: bytes):
    if len(data) != 32:
        return None
    y = int.from_bytes(data, "little")
    sign = y >> 255
    y &= (1 << 255) - 1
    x = _recover_x(y, sign)
    if x is None:
        return None
    return (x, y, 1, x * y % P)


_G_Y = 4 * _inv(5) % P
_G_X = _recover_x(_G_Y, 0)
G = (_G_X, _G_Y, 1, _G_X * _G_Y % P)


def _expand_secret(secret: bytes):
    if len(secret) != 32:
        raise ValueError("an Ed25519 secret seed must be 32 bytes")
    digest = _sha512(secret)
    scalar = int.from_bytes(digest[:32], "little")
    scalar &= (1 << 254) - 8
    scalar |= 1 << 254
    return scalar, digest[32:]


def public_key(secret: bytes) -> bytes:
    """Return the 32-byte public key for a 32-byte secret seed."""
    scalar, _ = _expand_secret(secret)
    return _point_compress(_point_mul(scalar, G))


def sign(secret: bytes, message: bytes) -> bytes:
    """Return the 64-byte detached signature for message."""
    scalar, prefix = _expand_secret(secret)
    public = _point_compress(_point_mul(scalar, G))
    nonce = int.from_bytes(_sha512(prefix + message), "little") % L
    encoded_r = _point_compress(_point_mul(nonce, G))
    challenge = int.from_bytes(_sha512(encoded_r + public + message), "little") % L
    s = (nonce + challenge * scalar) % L
    return encoded_r + int.to_bytes(s, 32, "little")


def verify(public: bytes, message: bytes, signature: bytes) -> bool:
    """Return True only for a valid Ed25519 signature."""
    if len(public) != 32 or len(signature) != 64:
        return False
    point_a = _point_decompress(public)
    if point_a is None:
        return False
    encoded_r = signature[:32]
    s = int.from_bytes(signature[32:], "little")
    if s >= L:
        return False
    point_r = _point_decompress(encoded_r)
    if point_r is None:
        return False
    challenge = int.from_bytes(_sha512(encoded_r + public + message), "little") % L
    left = _point_mul(s, G)
    right = _point_add(point_r, _point_mul(challenge, point_a))
    return _point_compress(left) == _point_compress(right)
