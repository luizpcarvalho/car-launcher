package app.carlauncher.core.common.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationModeMachineTest {
    @Test
    fun transitionsToTargetAndRespectsManualPan() {
        val machine = LocationModeMachine(followMode = 1, rotateMode = 2, maxSteps = 3)
        machine.request(2)
        assertEquals(LocationModeMachine.Decision.ADVANCE, machine.decide(1, true, 0))
        assertTrue(machine.onModeChanged(1))
        machine.stopAdvancingForManualPan()
        assertFalse(machine.onModeChanged(0)) // NOT_FOLLOW means manual pan
        assertTrue(machine.onModeChanged(1)) // FOLLOW -> rotate correction
        assertFalse(machine.onModeChanged(2))
        assertEquals(LocationModeMachine.Decision.REACHED, machine.decide(2, true, 1))
    }

    @Test
    fun retryRequiresSettledFollowAndHonorsCooldown() {
        val machine = LocationModeMachine(followMode = 1, rotateMode = 2, maxSteps = 1)
        machine.request(2)
        assertEquals(LocationModeMachine.Decision.ADVANCE, machine.decide(1, true, 10))
        assertEquals(LocationModeMachine.Decision.GIVE_UP, machine.decide(0, true, 11))
        machine.giveUp(11, retryAfterMs = 100)
        assertFalse(machine.retryIfFollow(2, 1, true, 50))
        assertFalse(machine.retryIfFollow(2, 0, true, 111))
        assertTrue(machine.retryIfFollow(2, 1, true, 111))
    }
}
