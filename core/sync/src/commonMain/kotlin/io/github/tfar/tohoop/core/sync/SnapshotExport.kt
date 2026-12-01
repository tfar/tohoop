package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import kotlin.time.Instant

/**
 * The snapshot content of this state (ADR-0003). Completions before [foldBefore] fold into
 * monthly counts, except the last one of each task, which keeps the last done date. Deleted
 * entities whose deletion is older than [gcBefore] are left out.
 */
internal fun CrdtState.export(
    id: Hlc,
    frontier: Map<DeviceId, Long>,
    foldBefore: Instant,
    gcBefore: Instant,
): SnapshotDto {
    val horizon = maxOf(gcHorizon, gcBefore.toEpochMilliseconds())
    val facts = activeCompletions()
    val recent = facts.filter { it.at >= foldBefore }
    val recentTasks = recent.mapTo(mutableSetOf()) { it.task }
    val old = facts.filter { it.at < foldBefore }
    val kept =
        old
            .filter { it.task !in recentTasks }
            .groupBy { it.task }
            .map { (_, ofTask) ->
                ofTask.maxWith(compareBy<Op.Complete> { it.at }.thenBy { it.completionId.value })
            }
    val toFold = old - kept.toSet()
    return SnapshotDto(
        formatVersion = SnapshotCodec.FORMAT_VERSION,
        id = id.encode(),
        createdBy = id.node.value,
        frontier = frontier.mapKeys { it.key.value },
        gcHorizon = horizon,
        foldHorizon = maxOf(foldBefore, fold.horizon ?: foldBefore).toString(),
        entities = exportEntities(horizon),
        completions =
            (recent + kept).map {
                CompletionDto(
                    it.hlc.encode(),
                    it.author.value,
                    it.task.value,
                    it.at.toString(),
                )
            },
        // Keep revocations of completions that a reader may still hold or still receive.
        revoked =
            revokedCompletions
                .filter { completion ->
                    allCompletions[completion]?.let { it.at >= foldBefore } ?: true
                }.map { it.value },
        kept = kept.map { it.completionId.value },
        folded = Folding.add(fold.counts, toFold),
        history = exportHistory(horizon),
    )
}

/** History of tasks that the snapshot keeps, without changes older than [horizon]. */
private fun CrdtState.exportHistory(horizon: Long): Map<String, List<ChangeDto>> {
    val tasks = exportEntities(horizon).filter { it.type == EntityType.TASK.wireName }.mapTo(mutableSetOf()) { it.id }
    return history
        .all()
        .filterKeys { it in tasks }
        .mapValues { (_, changes) ->
            changes.filter { it.hlc.wallMillis >= horizon }.map {
                ChangeDto(
                    it.hlc.encode(),
                    it.author.value,
                    it.changes,
                )
            }
        }.filterValues { it.isNotEmpty() }
}

private fun CrdtState.exportEntities(horizon: Long): List<EntityDto> =
    records.entries
        .filterNot { (_, record) ->
            record.isDeleted &&
                checkNotNull(record.fields[Fields.DELETED]).hlc.wallMillis < horizon
        }.sortedWith(compareBy({ it.key.type }, { it.key.id }))
        .map { (ref, record) ->
            EntityDto(
                type = ref.type.wireName,
                id = ref.id,
                firstSeen = record.firstSeen.encode(),
                fields = record.fields.mapValues { (_, r) -> RegisterDto(r.value, r.hlc.encode()) },
                sets =
                    record.sets.mapValues { (_, set) ->
                        SetDto(
                            set.adds.mapValues { (_, tags) ->
                                tags.map { it.encode() }.sorted()
                            },
                            set.removed.map { it.encode() }.sorted(),
                        )
                    },
            )
        }

/** A canonical text form of the full state, including clocks. Tests compare it. */
internal fun CrdtState.canonicalDump(): String =
    buildString {
        records.entries.sortedWith(compareBy({ it.key.type }, { it.key.id })).forEach { (ref, record) ->
            appendLine("${ref.type.wireName}/${ref.id} first=${record.firstSeen}")
            record.fields.entries.sortedBy { it.key }.forEach { (name, register) ->
                appendLine("  $name=${register.value} @${register.hlc}")
            }
            record.sets.entries.sortedBy { it.key }.forEach { (name, set) ->
                val adds =
                    set.adds.entries
                        .sortedBy { it.key }
                        .joinToString { "${it.key}=${it.value.sorted()}" }
                appendLine("  $name:set adds=[$adds] removed=${set.removed.sorted()}")
            }
        }
        allCompletions.keys
            .map { it.value }
            .sorted()
            .forEach { appendLine("completion $it") }
        revokedCompletions.map { it.value }.sorted().forEach { appendLine("revoked $it") }
        history.all().entries.sortedBy { it.key }.forEach { (task, changes) ->
            changes.forEach { change ->
                // Sorted by key, as toSortedMap() did. toSortedMap() exists only on the JVM (ADR-0033).
                val sorted =
                    change.changes.entries
                        .sortedBy { it.key }
                        .associate { it.key to it.value }
                appendLine("history $task ${change.hlc} ${change.author.value} $sorted")
            }
        }
    }
