package io.github.surfdevops.surfapikit.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EncryptedPrefsRecoveryTest {
    private val actions = mutableListOf<String>()

    private fun open(failures: Int): String {
        var remaining = failures
        return openWithRecovery(
            create = { if (remaining-- > 0) throw IllegalStateException("keystore") else "ok" },
            deleteFile = { actions += "file" },
            deleteMasterKey = { actions += "key" },
        )
    }

    @Test
    fun `falha passageira nao apaga a sessao`() {
        assertEquals("ok", open(failures = 1))
        assertEquals(emptyList<String>(), actions)
    }

    @Test
    fun `arquivo ilegivel e recriado sem mexer na chave mestra`() {
        assertEquals("ok", open(failures = 2))
        assertEquals(listOf("file"), actions)
    }

    @Test
    fun `chave mestra perdida e recriada por ultimo`() {
        assertEquals("ok", open(failures = 3))
        assertEquals(listOf("file", "file", "key"), actions)
    }

    @Test
    fun `se nada resolve o erro aparece`() {
        assertThrows(IllegalStateException::class.java) { open(failures = 4) }
    }

    @Test
    fun `so 401 e 403 encerram a sessao no refresh`() {
        assertEquals(listOf(401, 403), listOf(400, 401, 403, 408, 429, 500, 502, 503).filter(::isRefreshTokenRejected))
    }
}
