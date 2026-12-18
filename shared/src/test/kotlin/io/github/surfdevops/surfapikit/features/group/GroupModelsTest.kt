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

    @Test
    fun `parametros com planos como objeto`() {
        val body = """{"sucesso":0,"resultado":{"tipo":"FAMILIA","limiteIntegrantes":5,
            "planoFamilia":{"coPlano":101,"nuPlano":"9001","nome":"Plano Família 70GB","valor":59.9},
            "planosPermitidos":[{"coPlano":101,"nuPlano":"9001","nome":"Plano Família 70GB","valor":59.9}],
            "faixas":[{"linhas":2,"total":99.9,"valorPorLinha":49.95}],"planosTitularExigidos":["9001"],
            "titular":{"podeCriar":true,"motivo":null}},"transaction":{"globalTransactionId":"g"}}"""
        val params = json.decodeFromString<GroupResponse<GroupParameters>>(body).resultado
        assertEquals("9001", params.planoFamilia?.nuPlano)
        assertEquals(101, params.planosPermitidos.single().coPlano)
        assertEquals(9990, params.faixas.single().total.toCents())
        assertTrue(params.titular!!.podeCriar)
    }

    @Test
    fun `programada com pix pendente em centavos`() {
        val body = """{"status":"PAUSED","proximaRecarga":null,"diaCobranca":10,"tentativas":3,"podePagarPix":true,"valorPendente":7980}"""
        val rec = json.decodeFromString<GroupRecurrence>(body)
        assertTrue(rec.isPaused)
        assertTrue(rec.podePagarPix)
        assertEquals(7980, rec.valorPendente)
    }

    @Test
    fun `recarga avulsa aguardando pagamento com itens`() {
        val body = """{"paymentId":"pay_abc","formaPagamento":"CARTAO","status":"AGUARDANDO_PAGAMENTO","valorTotal":79.8,
            "itens":[{"msisdn":5511988880000,"planoId":88,"nuPlano":"0450","noPlano":"Plano 15GB","valor":39.9,"desconto":0,"statusRecarga":"PENDENTE","nsu":null}]}"""
        val result = json.decodeFromString<GroupRechargeResult>(body)
        assertTrue(result.isPending)
        assertFalse(result.isApproved)
        assertEquals("5511988880000", result.itens.single().msisdn)
    }

    @Test
    fun `recarga avulsa manda o header de idempotencia`() {
        val endpoint = GroupEndpoint("x", io.github.surfdevops.surfapikit.core.HttpMethod.Post, mapOf("x-idempotency-key" to "k1"))
        assertEquals("k1", endpoint.headers["x-idempotency-key"])
        assertEquals("application/json", endpoint.headers["Content-Type"])
    }

    @Test
    fun `pix da renovacao com e sem codigo`() {
        val first = json.decodeFromString<GroupPix>("""{"pixId":"p1","codigo":"000201","qrCodeUrl":null,"expiraEm":"2026-12-14T15:00:00.000Z","valor":26999,"pixJaGerado":false}""")
        assertEquals("000201", first.codigo)
        assertEquals(26999, first.valor)
        val again = json.decodeFromString<GroupPix>("""{"pixId":"p1","codigo":null,"valor":26999,"pixJaGerado":true}""")
        assertNull(again.codigo)
        assertTrue(again.pixJaGerado)
    }

    @Test
    fun `historico com cobranca recusada`() {
        val body = """{"sucesso":0,"resultado":[
            {"coPagamento":"pay_2","dtCobranca":"2026-12-03T03:00:00.000Z","vlTotal":269.99,"status":"charge_declined","cartaoFinal":4821,"itens":[]},
            {"coPagamento":"pay_1","dtCobranca":"2026-11-03T03:00:00.000Z","vlTotal":269.99,"status":"completed","cartaoFinal":"4821",
             "itens":[{"msisdn":5511988880000,"coPlano":103,"vlPlano":67.5,"vlDesconto":2.4,"status":"recharge_done","nsu":"1","erro":null}]}]}"""
        val charges = json.decodeFromString<GroupResponse<List<GroupCharge>>>(body).resultado
        assertTrue(charges[0].isDeclined)
        assertEquals("4821", charges[0].cartaoFinal)
        assertFalse(charges[1].isDeclined)
        assertTrue(GroupCharge(status = "failed", itens = listOf(GroupChargeItem("5511988880000", status = "charge_declined"))).isDeclined)
        assertEquals(6750, charges[1].itens.single().vlPlano.toCents())
    }

    @Test
    fun `consumo do integrante no formato da home`() {
        val ok = json.decodeFromString<GroupResponse<GroupConsumption>>(
            """{"sucesso":0,"resultado":{"qtVozAtribuido":500,"consumoVoz":100,"qtDadoAtribuido":20480,"consumoDado":11858.42,
                "qtSmsAtribuido":"100","consumoSms":0,"dtPlano":"2026-12-01T03:00:00.000Z","dtExpiracao":"2026-12-31T03:00:00.000Z"}}""",
        ).resultado
        assertEquals(20480.0, ok.qtDadoAtribuido!!, 0.001)
        assertEquals(11858.42, ok.consumoDado!!, 0.001)
        assertEquals(100.0, ok.qtSmsAtribuido!!, 0.001)
        assertFalse(ok.isEmpty)
        assertTrue(json.decodeFromString<GroupConsumption>("""{"consumoDado":null}""").isEmpty)
    }

    @Test
    fun `disponibilidade da operadora`() {
        val body = """{"sucesso":0,"resultado":{"coMvno":1,"grupo":{"habilitado":true,"motivo":null},
            "familia":{"habilitado":false,"motivo":"SEM_PARAMETRIZACAO"}},"transaction":{}}"""
        val result = json.decodeFromString<GroupResponse<GroupAvailability>>(body).resultado
        assertTrue(result.grupo.habilitado)
        assertFalse(result.familia.habilitado)
        assertEquals("SEM_PARAMETRIZACAO", result.familia.motivo)
    }

    @Test
    fun `integrante ve o grupo inteiro e o titular`() {
        val body = """{"sucesso":0,"transacao":"x","descricao":"Grupo consultado","resultado":{
            "coGrupo":101,"nome":"Minha família","tipo":"FAMILIA","papel":"INTEGRANTE","quantidadeIntegrantes":2,
            "titular":{"msisdn":5513905946256,"nome":"Titular Teste"},
            "valores":{"total":119.8,"economia":20},
            "integrantes":[{"msisdn":5513905946256,"nome":"Titular Teste","titular":true},{"msisdn":5513905946257,"nome":"Ana","titular":false}],
            "minhaLinha":{"msisdn":5513905946257,"nome":"Ana","titular":false}
        }}"""
        val detail = json.decodeFromString<GroupResponse<GroupDetail>>(body).resultado
        assertEquals("5513905946256", detail.titular?.msisdn)
        assertEquals("Titular Teste", detail.titular?.nome)
        assertEquals(2, detail.integrantes.size)
        assertEquals("5513905946257", detail.minhaLinha?.msisdn)
        assertNull(detail.cartaoProgramada)
    }

    @Test
    fun `consumo do integrante com o plano e o bonus de portabilidade`() {
        val body = """{"qtDadoAtribuido":20480,"consumoDado":15360,"dtExpiracao":"2027-01-17T14:51:29.000Z",
            "detalhe_plano":{"noPlano":"PLANO FAMÍLIA 70GB","nuPlano":"9979","valor":6990,"diasValidade":31,"qtDado":71680,"qtVoz":9999,"qtSms":100,"dadoPortabilidade":5120,"vozPortabilidade":0,"smsPortabilidade":0,"planoRecorrencia":null}}"""
        val usage = json.decodeFromString<GroupConsumption>(body)
        assertEquals(71680.0, usage.detalhePlano?.qtDado)
        assertEquals(5120, usage.detalhePlano?.dadoPortabilidade)
        val semPlano = json.decodeFromString<GroupConsumption>("""{"consumoDado":1,"detalhe_plano":null}""")
        assertNull(semPlano.detalhePlano)
    }

    @Test
    fun `aviso ao titular`() {
        val body = """{"sucesso":0,"transacao":"x","descricao":"Titular avisado","resultado":{"sent":true}}"""
        assertTrue(json.decodeFromString<GroupResponse<GroupOwnerNotice>>(body).resultado.sent)
    }
}
