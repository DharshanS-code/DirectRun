package dev.directrun.core.runtime

import java.util.Base64

/**
 * A public key this build is willing to trust for runtime packages.
 * [debugOnly] anchors are included only in debug builds.
 */
data class TrustAnchor(
    val keyId: String,
    val publicKeyBase64: String,
    val label: String,
    val debugOnly: Boolean,
) {
    val publicKeyBytes: ByteArray
        get() = Base64.getDecoder().decode(publicKeyBase64)
}

/**
 * The pinned public keys compiled into DirectRun. Trust exists only for these
 * keys; a manifest that names any other key is rejected. The release private
 * key is held offline and is never part of this repository.
 *
 * The development seed is public on purpose (see `tools/drp-sign/dev-seed.hex`)
 * and is trusted only by debug builds so test packages can be installed on a
 * device. Release anchors never include it.
 */
object DirectRunTrustAnchors {
    val release: List<TrustAnchor> = listOf(
        TrustAnchor(
            keyId = "directrun-release-2026-12",
            publicKeyBase64 = "8QPDaQy4CjkXQDzdJx2pkg9j1VzQQ1cDTA1cWJ9ts+w=",
            label = "DirectRun release key (2026-12)",
            debugOnly = false,
        )
    )

    val development: List<TrustAnchor> = listOf(
        TrustAnchor(
            keyId = "directrun-dev-test-2026-12",
            publicKeyBase64 = "0a6M7j9UsyyCQJbp5Zy/CTPJd3AhkJxzk2qpOZvvLro=",
            label = "Development test key (debug builds only)",
            debugOnly = true,
        )
    )

    fun forBuild(debug: Boolean): List<TrustAnchor> =
        if (debug) release + development else release
}
