package com.homepanel.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ce qui réveille l'écran, ce qui sonne, et les images gardées en mémoire. */
class WakeAndRingTest {
    private val id = "binary_sensor.presence_cuisine"

    @Test fun someoneArrivingWakesTheScreen() {
        val seen = HashMap<String, Boolean>()
        assertFalse("le premier état reçu ne compte pas", MotionWake.arrived(id, "on", seen))
        assertFalse(MotionWake.arrived(id, "off", seen))
        assertTrue(MotionWake.arrived(id, "on", seen))
        assertFalse("toujours là", MotionWake.arrived(id, "on", seen))
    }

    @Test fun aSensorComingBackWakesNobody() {
        for (silent in listOf("unavailable", "unknown", null)) {
            val seen = hashMapOf(id to false)
            assertFalse(MotionWake.arrived(id, silent, seen))
            assertFalse("de retour après $silent", MotionWake.arrived(id, "on", seen))
            assertFalse(MotionWake.arrived(id, "off", seen))
            assertTrue(MotionWake.arrived(id, "on", seen))
        }
    }

    @Test fun onlyARunningTimerNeedsTheClock() {
        val a = KitchenTimer(1, "10:00", 600_000); val b = KitchenTimer(2, "5:00", 300_000)
        assertFalse(KitchenTimers.running(emptyList()))
        assertTrue(KitchenTimers.running(listOf(a, b)))
        a.left = 60_000
        assertTrue(KitchenTimers.running(listOf(a, b)))
        b.left = 60_000
        assertFalse("toutes en pause", KitchenTimers.running(listOf(a, b)))
    }

    @Test fun theLowestAlarmVolumeIsSilent() {
        assertTrue("Android 8", TimerAlarm.tooLow(0, 0, 15, false))
        assertTrue("Android 9 et plus", TimerAlarm.tooLow(1, 1, 15, false))
        // Une minuterie garde le volume choisi, même bas.
        assertFalse(TimerAlarm.tooLow(1, 0, 15, false))
        assertFalse(TimerAlarm.tooLow(2, 1, 15, false))
    }

    @Test fun theSirenNeedsHalfTheVolume() {
        assertTrue(TimerAlarm.tooLow(2, 1, 15, true))
        assertTrue(TimerAlarm.tooLow(6, 0, 15, true))
        assertFalse(TimerAlarm.tooLow(7, 0, 15, true))
        // Le volume remis (deux tiers) suffit toujours : il n'est remonté qu'une fois.
        for (max in 1..30) assertFalse("$max", TimerAlarm.tooLow(maxOf(1, max * 2 / 3), 0, max, true))
    }

    @Test fun aSmallCoverIsNotShownLarge() {
        // Lue pour une carte de 260 px : relue pour la fenêtre de 700 px, gardée pour une case de 52 px.
        val card = coverFits(sample = 4, asked = 260, width = 300)
        assertFalse(card >= 700); assertTrue(card >= 260); assertTrue(card >= 52)
        // Image entière : la redemander plus grande ne servirait à rien.
        assertTrue(coverFits(sample = 1, asked = 260, width = 180) >= 700)
        // Photo géante réduite sous la largeur demandée pour tenir en mémoire : la même demande ne la relit pas.
        assertEquals(700, coverFits(sample = 8, asked = 700, width = 500))
    }

    @Test fun aTeamLogoIsReduced() {
        assertEquals(2, sampleSize(500, 500, 230))
        assertEquals(1, sampleSize(400, 400, 230))
        assertEquals(0, sampleSize(-1, -1, 230))
    }
}
