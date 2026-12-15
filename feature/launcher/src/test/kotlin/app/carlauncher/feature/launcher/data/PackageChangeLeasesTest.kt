package app.carlauncher.feature.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PackageChangeLeasesTest {
    @Test
    fun `multiplos observadores compartilham um registro`() {
        var registers = 0
        var unregisters = 0
        val leases =
            PackageChangeLeases(
                register = {
                    registers += 1
                    true
                },
                unregister = { unregisters += 1 },
            )

        val first = leases.acquire()
        val second = leases.acquire()

        assertEquals(1, registers)
        first()
        assertEquals(0, unregisters)
        second()
        assertEquals(1, unregisters)
    }

    @Test
    fun `release idempotente nao desregistra duas vezes`() {
        var unregisters = 0
        val leases =
            PackageChangeLeases(
                register = { true },
                unregister = { unregisters += 1 },
            )

        val release = leases.acquire()
        release()
        release()

        assertEquals(1, unregisters)
    }

    @Test
    fun `novo observador depois do ultimo release registra de novo`() {
        var registers = 0
        var unregisters = 0
        val leases =
            PackageChangeLeases(
                register = {
                    registers += 1
                    true
                },
                unregister = { unregisters += 1 },
            )

        leases.acquire()()
        leases.acquire()()

        assertEquals(2, registers)
        assertEquals(2, unregisters)
    }

    @Test
    fun `falha de registro nao entrega lease e permite nova tentativa`() {
        var attempts = 0
        val errors = mutableListOf<Throwable>()
        val leases =
            PackageChangeLeases(
                register = {
                    attempts += 1
                    if (attempts == 1) error("not ready")
                    true
                },
                unregister = {},
                onError = { errors.add(it) },
            )

        leases.acquire()()
        val release = leases.acquire()
        release()

        assertEquals(2, attempts)
        assertEquals(1, errors.size)
    }

    @Test
    fun `excecao ao desregistrar e reportada sem propagar`() {
        var unregisters = 0
        val errors = mutableListOf<Throwable>()
        val leases =
            PackageChangeLeases(
                register = { true },
                unregister = {
                    unregisters += 1
                    error("Not registered")
                },
                onError = { errors.add(it) },
            )

        leases.acquire()()

        assertEquals(1, unregisters)
        assertEquals(1, errors.size)
    }
}
