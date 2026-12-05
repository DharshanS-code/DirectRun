package dev.directrun.core.device

data class StorageSnapshot(
    val packageBytes: Long,
    val cacheBytes: Long,
    val freeBytes: Long,
)
