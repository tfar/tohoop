package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.Pause
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FeatureValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.serialization.json.JsonElement

/**
 * Changes of ADR-0044 to ADR-0052: reminders, sections, effort, prices, rotation and the
 * household pause. Each is one change with one undo.
 */
public class HouseholdCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val me: UserId,
) {
    /** My personal reminder of [task]; null removes it (ADR-0044). Only my devices see it. */
    public suspend fun setReminder(
        task: TaskId,
        reminder: Reminder?,
    ): Unit =
        coordinator.change {
            setFields(
                EntityRef(EntityType.USER, me.value),
                mapOf(Fields.remind(task.value) to FeatureValues.reminder(reminder)),
            )
        }

    /** The store section of a shopping item; quick add learns it for the title (ADR-0045). */
    public suspend fun setSection(
        task: TaskId,
        section: GrocerySection?,
    ): Unit = setTask(task, mapOf(Fields.SECTION to FeatureValues.section(section)))

    public suspend fun setEffort(
        task: TaskId,
        effort: Effort?,
    ): Unit = setTask(task, mapOf(Fields.EFFORT to FeatureValues.effort(effort)))

    /** The price of the row in hundredths; null removes it (ADR-0052). */
    public suspend fun setPrice(
        task: TaskId,
        hundredths: Long?,
    ): Unit = setTask(task, mapOf(Fields.PRICE to FeatureValues.price(hundredths)))

    /** Who takes turns on a chore; null removes the rotation (ADR-0048). */
    public suspend fun setRotation(
        task: TaskId,
        rotation: Rotation?,
    ): Unit = setTask(task, FeatureValues.rotation(rotation))

    /**
     * Pauses the household's chores, or with null ends the pause (ADR-0047): the fields go on
     * every list of the folder in one change.
     */
    public suspend fun setPause(pause: Pause?): Unit =
        coordinator.change {
            val fields = FeatureValues.pause(pause)
            state
                .materialize()
                .lists.keys
                .forEach { setFields(EntityRef(EntityType.LIST, it.value), fields) }
        }

    private suspend fun setTask(
        task: TaskId,
        fields: Map<String, JsonElement>,
    ) = coordinator.change { setFields(EntityRef(EntityType.TASK, task.value), fields) }
}
