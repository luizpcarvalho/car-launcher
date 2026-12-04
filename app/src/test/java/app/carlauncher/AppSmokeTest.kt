package app.carlauncher

import org.junit.Assert.assertNotNull
import org.junit.Test

class AppSmokeTest {
    @Test
    fun `application class is loadable`() {
        assertNotNull(CarLauncherApp::class.java.name)
    }
}
