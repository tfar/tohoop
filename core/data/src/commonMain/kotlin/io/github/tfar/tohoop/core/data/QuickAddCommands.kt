package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.GrocerySections
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.model.SortKeys
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FeatureValues
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.materialize

/**
 * Adds items written in the quick add syntax (ADR-0030): title, quantity, tags (found by name,
 * created if new) and repeat, in one change, so one undo removes all of it. A shopping item
 * without tags gets the shops of the last item with the same title: "Milch" goes to the shop
 * it went to last time.
 */
public class QuickAddCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
) {
    /**
     * Adds [items] at the end of [list] and returns their ids. [extraTag] goes on each item, for
     * example the active tag filter.
     */
    public suspend fun add(
        list: ListId,
        items: List<QuickAddResult>,
        extraTag: TagId? = null,
    ): List<TaskId> {
        val added = mutableListOf<TaskId>()
        coordinator.change {
            val view = state.materialize()
            val kind = view.lists[list]?.kind ?: return@change
            val tags =
                view.tags.values
                    .associateBy { it.name.lowercase() }
                    .mapValues { it.value.id }
                    .toMutableMap()
            val lastShops = lastShops(view, kind)
            val lastSections = lastSections(view, kind)
            var keys =
                view.tasks.values
                    .filter { it.listId == list && it.parentId == null }
                    .map { it.sortKey }
            for (item in items.filter { it.title.isNotBlank() }) {
                val id = TaskId(ids.next())
                val key = SortKeys.afterAll(keys)
                keys = keys + key
                val fields =
                    mutableMapOf(
                        Fields.LIST_ID to FieldValues.string(list.value),
                        Fields.TITLE to FieldValues.string(item.title.trim()),
                        Fields.NOTES to FieldValues.string(""),
                        Fields.QUANTITY to FieldValues.string(item.quantity),
                        Fields.SORT_KEY to FieldValues.string(key),
                        Fields.DONE to FieldValues.bool(false),
                    )
                item.recurrence?.let { fields[Fields.RECURRENCE] = FieldValues.recurrence(it) }
                item.due?.let { fields[Fields.DUE] = FieldValues.string(it.toString()) }
                item.price?.let { fields[Fields.PRICE] = FeatureValues.price(it) }
                // A shopping item goes to its learned section, else the built-in guess (ADR-0045).
                if (kind == ListKind.SHOPPING) {
                    val section = lastSections[item.title.trim().lowercase()] ?: GrocerySections.guess(item.title)
                    section?.let { fields[Fields.SECTION] = FeatureValues.section(it) }
                }
                setFields(EntityRef(EntityType.TASK, id.value), fields)
                val title = item.title.trim().lowercase()
                val remembered = if (item.tags.isEmpty()) lastShops[title].orEmpty() else emptyList()
                val tagIds =
                    item.tags.map { name -> tags.getOrPut(name.lowercase()) { newTag(name, kind) } } +
                        remembered + listOfNotNull(extraTag)
                tagIds.distinct().forEach { addToSet(EntityRef(EntityType.TASK, id.value), Fields.TAGS, it.value) }
                added += id
            }
        }
        return added
    }

    /**
     * The shop tags of the newest task with each title in shopping lists, by lowercase title.
     * Only shopping lists remember shops.
     */
    private fun lastShops(
        view: RepositoryView,
        kind: ListKind,
    ): Map<String, List<TagId>> {
        if (kind != ListKind.SHOPPING) return emptyMap()
        return view.tasks.values
            .filter { view.lists[it.listId]?.kind == ListKind.SHOPPING }
            .groupBy { it.title.trim().lowercase() }
            .mapValues { (_, same) ->
                same.maxBy { it.createdAt }.tags.filter { view.tags[it]?.kind == TagKind.SHOP }
            }.filterValues { it.isNotEmpty() }
    }

    /** The section of the newest shopping item with each title, by lowercase title (ADR-0045). */
    private fun lastSections(
        view: RepositoryView,
        kind: ListKind,
    ): Map<String, GrocerySection> {
        if (kind != ListKind.SHOPPING) return emptyMap()
        return view.tasks.values
            .filter { view.lists[it.listId]?.kind == ListKind.SHOPPING && it.section != null }
            .groupBy { it.title.trim().lowercase() }
            .mapValues { (_, same) -> checkNotNull(same.maxBy { it.createdAt }.section) { "filtered above" } }
    }

    /** A new tag: a shop in shopping lists, a general tag elsewhere. */
    private fun Replica.newTag(
        name: String,
        kind: ListKind,
    ): TagId {
        val id = TagId(ids.next())
        val tagKind = if (kind == ListKind.SHOPPING) TagKind.SHOP else TagKind.GENERAL
        setFields(
            EntityRef(EntityType.TAG, id.value),
            mapOf(Fields.NAME to FieldValues.string(name), Fields.KIND to FieldValues.tagKind(tagKind)),
        )
        return id
    }
}
