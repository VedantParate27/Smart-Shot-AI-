package com.smartshot.ai.analysis.grouping

import com.smartshot.ai.analysis.hash.DHashCalculator
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin grouping configuration for [PhotoGrouper].
 */
data class GroupingConfig(
    val maxHammingDistance: Int = 8,
    val minAverageLinkageSimilarity: Float = 0.85f,
    val minClusterAverageSimilarity: Float = 0.85f,
    val includeExactRepresentativesInNearDuplicateCheck: Boolean = false,
)

enum class GroupKind {
    EXACT_DUPLICATE,
    NEAR_DUPLICATE,
    MISC,
}

data class GroupedPhoto(
    val kind: GroupKind,
    val photoIds: List<Long>,
    val representativePhotoId: Long?,
    val averageSimilarity: Float,
    val selectionNote: String,
)

data class GroupingOutcome(
    val exactDuplicateGroups: List<GroupedPhoto>,
    val nearDuplicateGroups: List<GroupedPhoto>,
    val miscGroup: GroupedPhoto?,
) {
    val allGroups: List<GroupedPhoto>
        get() = buildList {
            addAll(exactDuplicateGroups)
            addAll(nearDuplicateGroups)
            if (miscGroup != null) add(miscGroup)
        }
}

/**
 * Deterministic 4-step offline photo grouping engine:
 * 1. Collapses exact SHA-256 `contentHash` duplicates into `EXACT_DUPLICATE` groups with one
 *    deterministic representative (earliest timestamp, tie-broken by smallest `photoId`).
 * 2. Builds candidate near-duplicate pairs using `dHash` Hamming distance, non-semantic
 *    [PairSimilarityChecker], and optional [EmbeddingVetoProvider].
 * 3. Runs deterministic average-linkage clustering per connected component in stable hash/ID order,
 *    rejecting weak clusters rather than forcing unrelated photos together.
 * 4. Places all unmatched photos into a single `MISC` group.
 */
class PhotoGrouper(
    private val config: GroupingConfig = GroupingConfig(),
    private val pairSimilarityChecker: PairSimilarityChecker = GrayscaleHistogramSimilarityChecker(
        maxHammingDistance = config.maxHammingDistance,
    ),
    private val embeddingVetoProvider: EmbeddingVetoProvider = NoOpEmbeddingVetoProvider,
) {

    fun group(candidates: List<PhotoCandidate>): GroupingOutcome {
        if (candidates.isEmpty()) {
            return GroupingOutcome(emptyList(), emptyList(), null)
        }

        val sortedInput = candidates.sortedWith(
            compareBy<PhotoCandidate>(
                { it.dateTakenMillis ?: Long.MAX_VALUE },
                { it.photoId },
            ),
        )

        // Step 1: Collapse exact SHA-256 duplicates.
        val hashBuckets = LinkedHashMap<String, MutableList<PhotoCandidate>>()
        val withoutDuplicateHash = mutableListOf<PhotoCandidate>()
        for (candidate in sortedInput) {
            val hash = candidate.contentHash?.trim()?.lowercase()
            if (hash.isNullOrEmpty()) {
                withoutDuplicateHash += candidate
            } else {
                hashBuckets.getOrPut(hash) { mutableListOf() }.add(candidate)
            }
        }

        val exactDuplicateGroups = mutableListOf<GroupedPhoto>()
        val step2Pool = ArrayList<PhotoCandidate>(withoutDuplicateHash.size + hashBuckets.size)
        step2Pool.addAll(withoutDuplicateHash)

        for ((hash, bucket) in hashBuckets.entries.sortedBy { it.key }) {
            if (bucket.size >= 2) {
                val ordered = bucket.sortedWith(
                    compareBy<PhotoCandidate>(
                        { it.dateTakenMillis ?: Long.MAX_VALUE },
                        { it.photoId },
                    ),
                )
                val representative = ordered.first()
                exactDuplicateGroups += GroupedPhoto(
                    kind = GroupKind.EXACT_DUPLICATE,
                    photoIds = ordered.map { it.photoId },
                    representativePhotoId = representative.photoId,
                    averageSimilarity = 1.0f,
                    selectionNote = "Exact SHA-256 match (${hash.take(12)}...)",
                )
                if (config.includeExactRepresentativesInNearDuplicateCheck) {
                    step2Pool += representative
                }
            } else {
                step2Pool += bucket.first()
            }
        }

        // Step 2: Build candidate pairs from remaining items in stable hash/ID order.
        val orderedPool = step2Pool.sortedWith(
            compareBy<PhotoCandidate>(
                { it.dHash ?: Long.MAX_VALUE },
                { it.photoId },
            ),
        )

        val unhashableIds = mutableListOf<Long>()
        val hashable = mutableListOf<PhotoCandidate>()
        for (item in orderedPool) {
            if (item.dHash == null) {
                unhashableIds += item.photoId
            } else {
                hashable += item
            }
        }

        val candidateById = hashable.associateBy { it.photoId }
        val adjacency = LinkedHashMap<Long, MutableSet<Long>>()
        for (item in hashable) {
            adjacency[item.photoId] = linkedSetOf()
        }

        val pairCache = HashMap<LongPair, PairEval>()

        for (i in 0 until hashable.size) {
            val a = hashable[i]
            val hashA = a.dHash ?: continue
            for (j in i + 1 until hashable.size) {
                val b = hashable[j]
                val hashB = b.dHash ?: continue
                val eval = evaluatePair(a, hashA, b, hashB)
                pairCache[orderedPair(a.photoId, b.photoId)] = eval
                if (eval.isCandidateEdge) {
                    adjacency.getValue(a.photoId).add(b.photoId)
                    adjacency.getValue(b.photoId).add(a.photoId)
                }
            }
        }

        // Step 3: Connected components + deterministic average-linkage clustering.
        val visited = HashSet<Long>()
        val nearDuplicateGroups = mutableListOf<GroupedPhoto>()
        val miscIds = ArrayList<Long>(unhashableIds.size)
        miscIds.addAll(unhashableIds)

        for (item in hashable) {
            val rootId = item.photoId
            if (!visited.add(rootId)) continue

            val component = mutableListOf<Long>()
            val queue = ArrayDeque<Long>()
            queue.addLast(rootId)

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                component += current
                val neighbors = adjacency[current].orEmpty().sorted()
                for (next in neighbors) {
                    if (visited.add(next)) {
                        queue.addLast(next)
                    }
                }
            }

            if (component.size < 2) {
                miscIds += component.first()
                continue
            }

            component.sort()
            val clusters = clusterComponentAverageLinkage(component, pairCache)

            for (clusterIds in clusters) {
                if (clusterIds.size < 2) {
                    miscIds.addAll(clusterIds)
                    continue
                }
                val avgSim = computeInternalAverageSimilarity(clusterIds, pairCache)
                if (avgSim >= config.minClusterAverageSimilarity) {
                    val orderedMembers = clusterIds.sortedWith(
                        compareBy<Long>(
                            { candidateById[it]?.dateTakenMillis ?: Long.MAX_VALUE },
                            { it },
                        ),
                    )
                    nearDuplicateGroups += GroupedPhoto(
                        kind = GroupKind.NEAR_DUPLICATE,
                        photoIds = orderedMembers,
                        representativePhotoId = orderedMembers.first(),
                        averageSimilarity = avgSim,
                        selectionNote = "Average-linkage cluster (${orderedMembers.size} photos, sim=${"%.2f".format(avgSim)})",
                    )
                } else {
                    miscIds.addAll(clusterIds)
                }
            }
        }

        val orderedMiscIds = miscIds.distinct().sortedWith(
            compareBy<Long>(
                { id -> candidates.firstOrNull { it.photoId == id }?.dateTakenMillis ?: Long.MAX_VALUE },
                { it },
            ),
        )

        val miscGroup = if (orderedMiscIds.isNotEmpty()) {
            GroupedPhoto(
                kind = GroupKind.MISC,
                photoIds = orderedMiscIds,
                representativePhotoId = null,
                averageSimilarity = 0f,
                selectionNote = "Unmatched unique photos",
            )
        } else {
            null
        }

        return GroupingOutcome(
            exactDuplicateGroups = exactDuplicateGroups,
            nearDuplicateGroups = nearDuplicateGroups,
            miscGroup = miscGroup,
        )
    }

    private fun evaluatePair(
        a: PhotoCandidate,
        hashA: Long,
        b: PhotoCandidate,
        hashB: Long,
    ): PairEval {
        val dist = DHashCalculator.hammingDistance(hashA, hashB)
        val simCheck = pairSimilarityChecker.evaluate(a, b, dist)
        val vetoDecision = embeddingVetoProvider.evaluatePair(a, b)
        val isCandidateEdge = dist <= config.maxHammingDistance &&
            simCheck.isSimilar &&
            !vetoDecision.veto

        return PairEval(
            similarity = if (vetoDecision.veto) 0f else simCheck.similarityScore,
            vetoed = vetoDecision.veto,
            isCandidateEdge = isCandidateEdge,
        )
    }

    private fun clusterComponentAverageLinkage(
        componentIds: List<Long>,
        pairCache: Map<LongPair, PairEval>,
    ): List<List<Long>> {
        val clusters = componentIds.map { mutableListOf(it) }.toMutableList()

        while (clusters.size > 1) {
            var bestI = -1
            var bestJ = -1
            var bestAvgSim = -1f
            var bestKeyA = Long.MAX_VALUE
            var bestKeyB = Long.MAX_VALUE

            for (i in 0 until clusters.size) {
                for (j in i + 1 until clusters.size) {
                    val avgSim = averageCrossClusterSimilarity(clusters[i], clusters[j], pairCache)
                        ?: continue
                    if (avgSim < config.minAverageLinkageSimilarity) continue

                    val keyA = clusters[i].min()
                    val keyB = clusters[j].min()
                    val isBetter = avgSim > bestAvgSim ||
                        (avgSim == bestAvgSim && (keyA < bestKeyA || (keyA == bestKeyA && keyB < bestKeyB)))
                    if (isBetter) {
                        bestAvgSim = avgSim
                        bestI = i
                        bestJ = j
                        bestKeyA = keyA
                        bestKeyB = keyB
                    }
                }
            }

            if (bestI == -1 || bestJ == -1) break

            clusters[bestI].addAll(clusters[bestJ])
            clusters[bestI].sort()
            clusters.removeAt(bestJ)
        }

        return clusters
    }

    private fun averageCrossClusterSimilarity(
        a: List<Long>,
        b: List<Long>,
        pairCache: Map<LongPair, PairEval>,
    ): Float? {
        var sum = 0f
        var count = 0
        for (idA in a) {
            for (idB in b) {
                val eval = pairCache[orderedPair(idA, idB)] ?: return null
                if (eval.vetoed) return null
                sum += eval.similarity
                count++
            }
        }
        return if (count > 0) sum / count.toFloat() else null
    }

    private fun computeInternalAverageSimilarity(
        ids: List<Long>,
        pairCache: Map<LongPair, PairEval>,
    ): Float {
        if (ids.size < 2) return 0f
        var sum = 0f
        var count = 0
        for (i in 0 until ids.size) {
            for (j in i + 1 until ids.size) {
                val eval = pairCache[orderedPair(ids[i], ids[j])] ?: continue
                sum += eval.similarity
                count++
            }
        }
        return if (count > 0) sum / count.toFloat() else 0f
    }

    private fun orderedPair(a: Long, b: Long): LongPair = LongPair(min(a, b), max(a, b))

    private data class LongPair(val first: Long, val second: Long)

    private data class PairEval(
        val similarity: Float,
        val vetoed: Boolean,
        val isCandidateEdge: Boolean,
    )
}
