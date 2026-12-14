package dev.fileagent.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DayPartTest {
    @Test
    fun hoursPickTheRightHello() {
        assertEquals(DayPart.Evening, dayPart(4))
        assertEquals(DayPart.Morning, dayPart(5))
        assertEquals(DayPart.Morning, dayPart(11))
        assertEquals(DayPart.Afternoon, dayPart(12))
        assertEquals(DayPart.Afternoon, dayPart(17))
        assertEquals(DayPart.Evening, dayPart(18))
        assertEquals(DayPart.Evening, dayPart(0))
    }
}
