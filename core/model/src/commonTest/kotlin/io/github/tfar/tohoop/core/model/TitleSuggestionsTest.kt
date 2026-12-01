package io.github.tfar.tohoop.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TitleSuggestionsTest {
    private val shop = ListId("shop")
    private val bakery = ListId("bakery")
    private val chores = ListId("chores")

    private fun past(
        title: String,
        list: ListId = shop,
        day: Int = 1,
    ) = PastTitle(title, list, Instant.parse("2026-11-${day.toString().padStart(2, '0')}T10:00:00Z"))

    private val history =
        listOf(
            past("Milk", day = 1),
            past("milk ", day = 5),
            past("Oat milk", bakery, day = 9),
            past("Mineral water", day = 3),
            past("Butter milk", chores, day = 10),
            past("Mint", day = 8),
        )

    @Test
    fun prefixFirstThenMostUsedThenRecent() {
        assertEquals(
            listOf("milk", "Mint", "Mineral water", "Oat milk"),
            TitleSuggestions.suggest("mi", history, setOf(shop, bakery), exclude = emptySet()),
        )
    }

    @Test
    fun onlyTheGivenListsAndNotTheExcludedOrExactTitles() {
        assertEquals(listOf("Oat milk"), TitleSuggestions.suggest("milk", history, setOf(shop, bakery), emptySet()))
        assertEquals(
            listOf("Mineral water"),
            TitleSuggestions.suggest("min", history, setOf(shop), exclude = setOf("MINT")),
        )
    }

    @Test
    fun emptyInputSuggestsNothing() {
        assertEquals(emptyList(), TitleSuggestions.suggest("  ", history, setOf(shop), emptySet()))
    }
}
