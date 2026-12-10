package com.smartshot.ai.analysis.hash

import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure-Kotlin SHA-256 content hasher with streaming support and size-bucket pre-filtering so
 * unique-size files are never hashed unnecessarily.
 */
object Sha256Hasher {

    private const val DEFAULT_BUFFER_SIZE: Int = 64 * 1024
    private const val HEX_CHARS: String = "0123456789abcdef"

    /**
     * Computes a lowercase 64-character SHA-256 hex digest of [bytes].
     */
    fun hash(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return toHex(digest)
    }

    /**
     * Computes a lowercase 64-character SHA-256 hex digest by streaming [inputStream] in fixed
     * chunks without retaining raw image bytes in memory.
     */
    fun hash(inputStream: InputStream, bufferSize: Int = DEFAULT_BUFFER_SIZE): String {
        require(bufferSize > 0) { "bufferSize must be positive, got $bufferSize" }
        val messageDigest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(bufferSize)
        var bytesRead = inputStream.read(buffer)
        while (bytesRead != -1) {
            if (bytesRead > 0) {
                messageDigest.update(buffer, 0, bytesRead)
            }
            bytesRead = inputStream.read(buffer)
        }
        return toHex(messageDigest.digest())
    }

    /**
     * Groups [items] by byte size and retains only buckets containing 2 or more items. Items
     * with unique sizes cannot be exact byte-for-byte duplicates.
     */
    fun <T> groupByMatchingSize(
        items: Iterable<T>,
        sizeSelector: (T) -> Long,
    ): Map<Long, List<T>> {
        val buckets = LinkedHashMap<Long, MutableList<T>>()
        for (item in items) {
            val size = sizeSelector(item)
            if (size <= 0L) continue
            buckets.getOrPut(size) { mutableListOf() }.add(item)
        }
        return buckets.filterValues { it.size >= 2 }
    }

    /**
     * Two-stage exact-duplicate finder:
     * 1. Pre-groups items by byte size and skips singleton sizes.
     * 2. Invokes [hashProvider] only on candidate items in shared-size buckets and returns
     *    SHA-256 groups with 2 or more matching items.
     */
    inline fun <T> findExactDuplicateBuckets(
        items: Iterable<T>,
        crossinline sizeSelector: (T) -> Long,
        hashProvider: (T) -> String?,
    ): Map<String, List<T>> {
        val sizeBuckets = groupByMatchingSize(items) { sizeSelector(it) }
        if (sizeBuckets.isEmpty()) return emptyMap()

        val hashBuckets = LinkedHashMap<String, MutableList<T>>()
        for (candidates in sizeBuckets.values) {
            for (item in candidates) {
                val digest = hashProvider(item)?.trim()?.lowercase()
                if (!digest.isNullOrEmpty()) {
                    hashBuckets.getOrPut(digest) { mutableListOf() }.add(item)
                }
            }
        }
        return hashBuckets.filterValues { it.size >= 2 }
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[value ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[value and 0x0F]
        }
        return String(chars)
    }
}
