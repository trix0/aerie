package app.aerie.power

import app.aerie.power.application.LidSleep
import app.aerie.power.application.StayAwakeWithLidClosed
import app.aerie.power.infrastructure.MacLidSleep
import app.aerie.power.infrastructure.WindowsLidSleep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StayAwakeTest {
    private class FakeLid(var awake: Boolean = false, var refuse: String? = null) : LidSleep {
        override val supported = true
        override val scope = "while plugged in"
        override fun staysAwake() = awake
        override fun setStaysAwake(awake: Boolean): String? = refuse ?: null.also { this.awake = awake }
    }

    @Test fun `the setting is read from the system and changed there`() {
        val lid = FakeLid()
        val stay = StayAwakeWithLidClosed(lid)
        assertNull(stay.state.value.staysAwake)
        assertEquals(false, stay.refresh().staysAwake)
        lid.awake = true // changed outside Aerie
        assertEquals(true, stay.refresh().staysAwake)
        assertEquals(false, stay(false).staysAwake)
        assertFalse(lid.awake)
    }

    @Test fun `a refused change keeps the old value and says why until dismissed`() {
        val stay = StayAwakeWithLidClosed(FakeLid(refuse = "Cancelled: nothing was changed."))
        val state = stay(true)
        assertEquals(false, state.staysAwake)
        assertEquals("Cancelled: nothing was changed.", state.problem)
        stay.dismissProblem()
        assertNull(stay.state.value.problem)
    }

    @Test fun `computers without the setting are not offered it`() {
        val stay = StayAwakeWithLidClosed(LidSleep.None)
        assertFalse(stay.state.value.supported)
        assertTrue(stay(true).problem != null)
    }

    @Test fun `powercfg's lid action is read by its values, whatever the language`() {
        val sleeps = """
            Power Setting GUID: 5ca83367-6e45-459f-a27b-476b1d01c936  (Lid close action)
              GUID Alias: LIDACTION
              Possible Setting Index: 000
              Possible Setting Friendly Name: Do nothing
              Possible Setting Index: 001
              Possible Setting Friendly Name: Sleep
            Current AC Power Setting Index: 0x00000001
            Current DC Power Setting Index: 0x00000001
        """.trimIndent()
        assertEquals(false, WindowsLidSleep.pluggedInStaysAwakeIn(sleeps))
        assertEquals(true, WindowsLidSleep.pluggedInStaysAwakeIn(sleeps.replace("AC Power Setting Index: 0x00000001", "AC Power Setting Index: 0x00000000")))
        assertEquals(true, WindowsLidSleep.pluggedInStaysAwakeIn("Aktueller Wechselstromindex: 0x00000000\nAktueller Gleichstromindex: 0x00000001"))
        assertNull(WindowsLidSleep.pluggedInStaysAwakeIn("Power Scheme GUID: 381b4222-f694-41f0-9685-ff5bb260df2e  (Balanced)"))
    }

    @Test fun `pmset's SleepDisabled is read, missing meaning off`() {
        assertTrue(MacLidSleep.sleepDisabledIn("System-wide power settings:\n SleepDisabled\t\t1\nCurrently in use:\n sleep 1"))
        assertFalse(MacLidSleep.sleepDisabledIn(" SleepDisabled\t\t0"))
        assertFalse(MacLidSleep.sleepDisabledIn("Currently in use:\n sleep 1"))
    }
}
