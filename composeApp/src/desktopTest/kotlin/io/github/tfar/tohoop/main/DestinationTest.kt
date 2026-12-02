package io.github.tfar.tohoop.main

import io.github.tfar.tohoop.core.model.ListId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The back stack rules of the bar and rail (ADR-0037). */
class DestinationTest {
    private val list = Route.ListDetail(ListId("l1"))

    @Test
    fun theNewestDestinationOnTheStackIsSelected() {
        assertEquals(Destination.LISTS, listOf(Route.Lists).destination())
        assertEquals(Destination.LISTS, listOf(Route.Lists, list).destination())
        assertEquals(
            Destination.LISTS,
            listOf(Route.Lists, Route.Settings, Route.About).destination(),
            "Settings is in Lists",
        )
        assertEquals(Destination.ALL_TASKS, listOf(Route.Lists, Route.AllTasks, list).destination())
        assertEquals(Destination.STATS, listOf<Route>(Route.Lists, Route.Stats).destination())
    }

    @Test
    fun choosingADestinationKeepsListsAtTheRoot() {
        val stack = mutableListOf(Route.Lists, list)
        stack.select(Destination.PEOPLE)
        assertEquals(listOf(Route.Lists, Route.People), stack)
        stack.select(Destination.LISTS)
        assertEquals(listOf<Route>(Route.Lists), stack)
    }

    @Test
    fun choosingTheShownDestinationAgainGoesToItsFirstScreen() {
        val stack = mutableListOf(Route.Lists, Route.AllTasks, list)
        stack.select(Destination.ALL_TASKS)
        assertEquals(listOf(Route.Lists, Route.AllTasks), stack)
    }

    @Test
    fun theCompactBarShowsOnlyOnTheFirstScreenOfADestination() {
        assertTrue(listOf<Route>(Route.Lists).atDestinationRoot())
        assertTrue(listOf(Route.Lists, Route.Stats).atDestinationRoot())
        assertFalse(listOf(Route.Lists, list).atDestinationRoot())
        assertFalse(listOf(Route.Lists, Route.Settings).atDestinationRoot())
        assertFalse(listOf(Route.Lists, Route.Settings, Route.About).atDestinationRoot())
    }
}
