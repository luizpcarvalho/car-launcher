package app.carlauncher.feature.launcher.data

import java.util.concurrent.atomic.AtomicBoolean

@Suppress("TooGenericExceptionCaught")
internal class PackageChangeLeases(
    private val register: () -> Boolean,
    private val unregister: () -> Unit,
    private val onError: (Throwable) -> Unit = {},
) {
    private val lock = Any()
    private var activeLeases = 0
    private var registered = false

    fun acquire(): () -> Unit {
        val acquired =
            synchronized(lock) {
                if (!registered) {
                    registered =
                        try {
                            register()
                        } catch (e: RuntimeException) {
                            onError(e)
                            false
                        }
                }
                if (registered) {
                    activeLeases += 1
                    true
                } else {
                    false
                }
            }
        if (!acquired) return {}
        val released = AtomicBoolean(false)
        return {
            if (released.compareAndSet(false, true)) {
                synchronized(lock) {
                    activeLeases -= 1
                    if (activeLeases == 0) {
                        try {
                            unregister()
                        } catch (e: RuntimeException) {
                            onError(e)
                        }
                        registered = false
                    }
                }
            }
        }
    }
}
