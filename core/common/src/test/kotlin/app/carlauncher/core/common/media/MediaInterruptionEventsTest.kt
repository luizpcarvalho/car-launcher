package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaInterruptionEventsTest {
    @Test
    fun `publish entrega sincronamente na thread do produtor`() {
        val producerThread = Thread.currentThread()
        var deliveredOn: Thread? = null
        var deliveredEvent: MediaInterruptionEvent? = null
        val listener: (MediaInterruptionEvent) -> Unit = { event ->
            deliveredOn = Thread.currentThread()
            deliveredEvent = event
        }
        MediaInterruptionEvents.registerListener(listener)
        try {
            val event = MediaInterruptionEvent.Started(MediaInterruptionKind.NAVIGATION_GUIDANCE)
            MediaInterruptionEvents.publish(event)

            assertEquals(producerThread, deliveredOn)
            assertEquals(event, deliveredEvent)
        } finally {
            MediaInterruptionEvents.unregisterListener(listener)
        }
    }
}
