package com.example.data.repository

/**
 * Pure chunking utilities for Cloud Firestore write batches.
 * Uses a conservative default of 450 operations per batch (below Firestore's 500-op hard limit).
 */
object FirestoreBatchUtils {
    const val SAFE_BATCH_LIMIT = 450

    fun <T> chunkOperations(
        operations: List<T>,
        batchLimit: Int = SAFE_BATCH_LIMIT
    ): List<List<T>> {
        require(batchLimit in 1..500) { "El tamaño del lote debe estar entre 1 y 500." }
        if (operations.isEmpty()) return emptyList()
        return operations.chunked(batchLimit)
    }

    /**
     * Executes arbitrary batch writes in safe chunks sequentially.
     * Throws on the first failing chunk so callers never report partial success.
     */
    suspend fun <T, B> executeInBatches(
        operations: List<T>,
        batchLimit: Int = SAFE_BATCH_LIMIT,
        createBatch: () -> B,
        applyOp: (B, T) -> Unit,
        commitBatch: suspend (B) -> Unit
    ): Int {
        val chunks = chunkOperations(operations, batchLimit)
        chunks.forEach { chunk ->
            val batch = createBatch()
            chunk.forEach { op -> applyOp(batch, op) }
            commitBatch(batch)
        }
        return chunks.size
    }
}
