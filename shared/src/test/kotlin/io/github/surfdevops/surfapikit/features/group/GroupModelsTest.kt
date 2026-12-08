package io.github.surfdevops.surfapikit.features.group

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Formatos das rotas reais do spec-mobile (módulo `grupos`). */
class GroupModelsTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }

    @Test
    fun `detalhe do titular com msisdn numerico e valores em reais`() {
        val body = """{"sucesso":0,"transacao":"x","descricao":"Grupo consultado","resultado":{
            "coGrupo":12,"nome":"Grupo 2","tipo":"GRUPO","papel":"TITULAR","quantidadeIntegrantes":2,
            "programada":{"status":"ACTIVE","proximaRecarga":"2026-12-10T03:00:00.000Z","diaCobranca":10,"tentativas":0},
            "cartaoProgramada":"c1","valores":{"total":69.8,"economia":0,"linhasNaFaixa":0,"valorPorLinhaFaixa":null},
            "integrantes":[{"msisdn":5511955551111,"nome":null,"titular":true,"plano":{"coPlano":301,"nome":"Plano 5GB","valor":29.9},"planoFamilia":false,"dtInclusao":null}]
        }}"""
        val detail = json.decodeFromString<GroupResponse<GroupDetail>>(body).resultado
        assertEquals("12", detail.coGrupo)
        assertEquals(GroupRole.TITULAR, detail.papel)
        assertEquals("5511955551111", detail.integrantes.single().msisdn)
        assertEquals(2990, detail.integrantes.single().plano?.valor.toCents())
        assertEquals(6980, detail.valores?.total.toCents())
        assertTrue(detail.programada!!.isActive)
        assertNull(detail.minhaLinha)
    }

    @Test
    fun `detalhe do integrante traz so a propria linha`() {
        val body = """{"sucesso":0,"resultado":{"coGrupo":"7","nome":"Amigos","tipo":"GRUPO","papel":"INTEGRANTE",
            "quantidadeIntegrantes":3,"programada":null,"minhaLinha":{"msisdn":"5513920074354","titular":false,"plano":{"coPlano":301,"valor":29.9}}}}"""
        val detail = json.decodeFromString<GroupResponse<GroupDetail>>(body).resultado
        assertEquals(GroupRole.INTEGRANTE, detail.papel)
        assertTrue(detail.integrantes.isEmpty())
        assertEquals("5513920074354", detail.minhaLinha?.msisdn)
    }

    @Test
    fun `programada pausada`() {
        assertTrue(GroupRecurrence(status = "PAUSED").isPaused)
        assertFalse(GroupRecurrence(status = "PAUSED").isActive)
    }

    @Test
    fun `ativacao sem dia nao manda campos nulos`() {
        val out = json.encodeToString(ActivateGroupRecurrenceRequest.serializer(), ActivateGroupRecurrenceRequest("5513920074354", "c1"))
        assertEquals("""{"msisdn":"5513920074354","cardId":"c1"}""", out)
    }
}
