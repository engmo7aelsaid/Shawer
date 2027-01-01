package app.shawer

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessTest {
    @Test fun otherServicesStayOn() {
        val us = "com.myapps.shawer"
        assertEquals(emptyList<String>(), Access.withoutUs("", us))
        assertEquals(listOf("a.b/.C", "d.e/d.e.F"), Access.withoutUs("a.b/.C:com.myapps.shawer/app.shawer.PuppeteerService:d.e/d.e.F", us))
        assertEquals(listOf("com.myapps.shawer2/.X"), Access.withoutUs("com.myapps.shawer2/.X", us))
    }
}
