package com.homepanel.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Les écrans de réglages de la tablette face à ce qui a été changé ailleurs (page web, Home Assistant). */
class SettingsScreensTest {
    private fun room(id: String, name: String, vararg ids: String) = Room(id, name).apply { for (i in ids) entities.add(RoomEntity(i)) }

    @Test fun aListShowsTheValueChosenElsewhere() {
        assertEquals(listOf(0, 1, 2, 5, 10, 12, 15), withCurrent(listOf(0, 1, 2, 5, 10, 15), 12))
        assertEquals(listOf(10, 20, 30, 60, 90), withCurrent(listOf(10, 20, 30, 60), 90))
        assertEquals(listOf(5, 10, 20), withCurrent(listOf(10, 20), 5))
    }

    @Test fun aListKeepsItsChoicesWhenTheValueIsOneOfThem() {
        val choices = listOf(10, 20, 30, 60)
        for (v in choices) assertEquals(choices, withCurrent(choices, v))
    }

    @Test fun anEditedRoomIsSavedIntoTodaysList() {
        val edited = room("r1", "Chambre de Léa", "light.lampe", "switch.prise")
        edited.entities[0].name = "Lampe de chevet"
        // La page web a enregistré entre-temps : mêmes pièces, mais de nouveaux objets.
        val now = listOf(room("r1", "Chambre", "light.lampe"), room("r2", "Salon", "light.plafond"))
        val saved = now.current(edited)
        assertSame(now[0], saved)
        assertEquals("Chambre de Léa", now[0].name)
        assertEquals(listOf("light.lampe", "switch.prise"), now[0].entities.map { it.id })
        assertEquals("Lampe de chevet", now[0].entities[0].name)
        assertEquals("Salon", now[1].name); assertEquals(listOf("light.plafond"), now[1].entities.map { it.id })
    }

    @Test fun theSameRoomKeepsItsDevices() {
        val edited = room("r1", "Chambre", "light.lampe", "switch.prise")
        assertSame(edited, listOf(edited).current(edited))
        assertEquals(2, edited.entities.size)
    }

    @Test fun aRoomDeletedElsewhereDoesNotComeBack() {
        val now = listOf(room("r2", "Salon", "light.plafond"))
        assertNull(now.current(room("r1", "Chambre", "light.lampe")))
        assertEquals(listOf("Salon"), now.map { it.name })
    }
}
