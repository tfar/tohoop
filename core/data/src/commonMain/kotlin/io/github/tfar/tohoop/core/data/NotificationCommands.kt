package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Notification settings (ADR-0013). The list setting is shared. Overrides, the summary time
 * and dismissals belong to the current user [me] and sync to all of the user's devices.
 */
public class NotificationCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val me: UserId,
) {
    /** The shared default for everyone: include [list] in the daily summary. */
    public suspend fun setListNotify(
        list: ListId,
        notify: Boolean,
    ): Unit =
        coordinator.change {
            setFields(
                EntityRef(EntityType.LIST, list.value),
                mapOf(
                    Fields.NOTIFY to FieldValues.bool(notify),
                ),
            )
        }

    /** My override for [list]. Null follows the shared setting again. */
    public suspend fun setMyOverride(
        list: ListId,
        notify: Boolean?,
    ): Unit =
        setMine(
            Fields.notifyOverride(list.value),
            when (notify) {
                null -> null
                true -> ON
                false -> OFF
            },
        )

    public suspend fun setMySummaryTime(time: LocalTime): Unit = setMine(Fields.NOTIFY_TIME, time.toString())

    /** Marks the summary of [date] as dismissed on all my devices. */
    public suspend fun dismissSummary(date: LocalDate): Unit =
        setMine(Fields.DISMISSED_SUMMARY, date.toString(), undoable = false)

    private suspend fun setMine(
        field: String,
        value: String?,
        undoable: Boolean = true,
    ) = coordinator.change(UndoKind.CHANGE.takeIf { undoable }) {
        setFields(
            EntityRef(EntityType.USER, me.value),
            mapOf(field to FieldValues.string(value)),
        )
    }

    private companion object {
        const val ON = "on"
        const val OFF = "off"
    }
}
