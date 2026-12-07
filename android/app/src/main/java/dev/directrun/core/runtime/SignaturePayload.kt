package dev.directrun.core.runtime

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Builds the exact bytes an Ed25519 package signature covers. The format is a
 * length-prefixed binary encoding (never JSON) so a Kotlin verifier and the
 * Python signer cannot disagree about escaping, key order or duplicate keys.
 *
 * Normative description: `docs/signature-scheme.md`.
 */
object SignaturePayload {
    private val MAGIC =
        "directrun.runtime-package/v1\nsignature-payload\n".toByteArray(Charsets.US_ASCII)

    fun build(manifest: RuntimeManifest): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            fun writeString(value: String) {
                val bytes = value.trim().toByteArray(Charsets.UTF_8)
                out.writeInt(bytes.size)
                out.write(bytes)
            }
            fun writeOptional(value: String?) {
                val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
                if (normalized == null) {
                    out.writeByte(0)
                } else {
                    out.writeByte(1)
                    writeString(normalized)
                }
            }

            out.write(MAGIC)
            writeString(manifest.schema)
            writeString(manifest.id)
            writeString(manifest.name)
            writeString(manifest.version)
            writeString(manifest.engine)
            writeString(manifest.architecture)
            writeString(manifest.abi)
            out.writeInt(manifest.minAndroidSdk)
            writeOptional(manifest.publisher)
            writeOptional(manifest.notes)

            out.writeInt(manifest.components.size)
            for (component in manifest.components) {
                writeString(component.path)
                out.writeLong(component.sizeBytes)
                writeString(component.sha256.lowercase())
            }

            out.writeInt(manifest.dependencies.size)
            for (dependency in manifest.dependencies) {
                writeString(dependency.id)
                writeOptional(dependency.minVersion)
                out.writeByte(if (dependency.optional) 1 else 0)
            }
        }
        return buffer.toByteArray()
    }
}
