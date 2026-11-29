package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * Seeded random tests (ADR-0002): every order of the same operations must give the same
 * state, and devices that sync in any order must end with the same state.
 */
class ConvergenceTest {
    private val lists = listOf("l1", "l2", "l3", "l4")
    private val tasks = listOf("t1", "t2", "t3", "t4", "t5")
    private val tags = listOf("shop-a", "shop-b", "urgent")

    /** Makes one random local change on [replica]. */
    private fun randomChange(
        replica: Replica,
        random: Random,
    ) {
        when (random.nextInt(10)) {
            0, 1 -> {
                replica.setFields(
                    listRef(lists.random(random)),
                    mapOf(
                        Fields.NAME to JsonPrimitive("n${random.nextInt(100)}"),
                        Fields.PARENT_ID to JsonPrimitive(lists.random(random)),
                    ),
                )
            }

            2, 3 -> {
                replica.setFields(
                    taskRef(tasks.random(random)),
                    mapOf(
                        Fields.LIST_ID to JsonPrimitive(lists.random(random)),
                        Fields.TITLE to JsonPrimitive("t${random.nextInt(100)}"),
                    ),
                )
            }

            4 -> {
                replica.addToSet(taskRef(tasks.random(random)), Fields.TAGS, tags.random(random))
            }

            5 -> {
                replica.removeFromSet(taskRef(tasks.random(random)), Fields.TAGS, tags.random(random))
            }

            6 -> {
                replica.complete(TaskId(tasks.random(random)))
            }

            7 -> {
                replica.state
                    .materialize()
                    .completions
                    .randomOrNull(random)
                    ?.let { replica.revoke(it.id) }
                    ?: replica.revoke(CompletionId("missing"))
            }

            8 -> {
                replica.delete(
                    if (random.nextBoolean()) listRef(lists.random(random)) else taskRef(tasks.random(random)),
                )
            }

            else -> {
                replica.addToSet(userRef(replica.userId.value), Fields.FAVORITES, lists.random(random))
            }
        }
    }

    @Test
    fun anyOrderOfTheSameOperationsGivesTheSameState() {
        repeat(SEEDS) { seed ->
            val random = Random(seed)
            val clock = FakeClock()
            val replicas = listOf("dev_a", "dev_b", "dev_c").map { Replica(device(it), user("u_$it"), clock) }
            // Devices exchange operations now and then, so later operations build on others.
            val all = mutableListOf<Op>()
            var exchanges = 0L
            repeat(OPS_PER_SEED) {
                val replica = replicas.random(random)
                randomChange(replica, random)
                clock.advance(random.nextInt(0, 3).milliseconds)
                if (random.nextInt(5) == 0) {
                    val target = replicas.random(random)
                    // Hand over operations directly, as if read from a segment of a helper device.
                    exchanges++
                    target.sync.applyRemoteSegment(
                        device("dev_exchange"),
                        exchanges,
                        replicas.flatMap { it.pendingOps },
                    )
                }
            }
            replicas.forEach { all += it.pendingOps }

            val expected = CrdtState().apply { all.forEach(::apply) }.canonicalDump()
            repeat(ORDERS_PER_SEED) {
                val shuffled = (all + all.shuffled(random).take(all.size / 3)).shuffled(random) // duplicates too
                val actual = CrdtState().apply { shuffled.forEach(::apply) }.canonicalDump()
                assertEquals(expected, actual, "seed $seed")
            }
        }
    }

    @Test
    fun devicesSyncingInRandomOrderConverge() =
        runTest {
            repeat(SEEDS) { seed ->
                val random = Random(seed)
                val clock = FakeClock()
                val remote = FakeRemoteStore.withRepository()
                val devices =
                    listOf("dev_a", "dev_b", "dev_c").map {
                        Replica(device(it), user("u_$it"), clock) to
                            SyncEngine(remote, Compressor.None)
                    }
                repeat(OPS_PER_SEED) {
                    val (replica, engine) = devices.random(random)
                    if (random.nextInt(3) == 0) {
                        assertTrue(engine.sync(replica) is SyncResult.Success, "seed $seed")
                    } else {
                        randomChange(replica, random)
                    }
                    clock.advance(random.nextInt(0, 3).milliseconds)
                }
                // Two full rounds: the first uploads everything, the second reads everything.
                repeat(2) { devices.forEach { (replica, engine) -> engine.sync(replica) } }

                val states = devices.map { it.first.state }
                states
                    .drop(
                        1,
                    ).forEach { assertEquals(states.first().canonicalDump(), it.canonicalDump(), "seed $seed") }
                states.drop(1).forEach { assertEquals(states.first().materialize(), it.materialize(), "seed $seed") }
                assertTrue(devices.all { it.first.pendingOps.isEmpty() })
            }
        }

    private companion object {
        const val SEEDS = 50
        const val OPS_PER_SEED = 120
        const val ORDERS_PER_SEED = 5
    }
}
