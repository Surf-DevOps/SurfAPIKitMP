package io.github.surfdevops.surfapikit.features.group

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exemplos de resposta do contrato "Grupo e Família — integrações com front e mobile"
 * (spec-mobile, 07/12/2026), decodificados com a mesma configuração do ApiClient.
 */
class GroupContractTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }

    private inline fun <reified T> ok(resultado: String): T =
        json.decodeFromString<GroupResponse<T>>(
            """{"sucesso":0,"transacao":"h","descricao":"ok","resultado":$resultado,
               "transaction":{"globalTransactionId":"u","localTransactionId":"u","localTransactionDate":"2026-12-07 13:00:00"}}""",
        ).resultado

    @Test
    fun `parametros com planos como objeto`() {
        val p = ok<GroupParameters>(
            """{ "tipo": "FAMILIA", "limiteIntegrantes": 5,
                 "planoFamilia": { "coPlano": 101, "nuPlano": "9001", "nome": "Plano Família 70GB", "valor": 59.9 },
                 "planosPermitidos": [ { "coPlano": 101, "nuPlano": "9001", "nome": "...", "valor": 59.9 } ],
                 "faixas": [ { "linhas": 2, "total": 99.9, "valorPorLinha": 49.95 } ],
                 "planosTitularExigidos": ["9001"], "titular": { "podeCriar": true, "motivo": null } }""",
        )
        assertEquals(GroupType.FAMILIA, p.tipo)
        assertEquals("9001", p.planoFamilia?.nuPlano)
        assertEquals(101, p.planosPermitidos.single().coPlano)
        assertEquals(5990, p.planoFamilia?.valor.toCents())
        assertTrue(p.titular!!.podeCriar)
    }

    @Test
    fun `parametros ainda aceitam planos como nuPlano em texto`() {
        val p = ok<GroupParameters>("""{ "limiteIntegrantes": 5, "planoFamilia": "9001", "planosPermitidos": ["9001", "0450"] }""")
        assertEquals("9001", p.planoFamilia?.nuPlano)
        assertEquals(listOf("9001", "0450"), p.planosPermitidos.map { it.nuPlano })
    }

    @Test
    fun `programada com PIX pendente em centavos`() {
        val r = ok<GroupRecurrence>(
            """{ "status": "PAUSED", "proximaRecarga": "2026-12-10T03:00:00.000Z", "diaCobranca": 10, "tentativas": 3,
                 "podePagarPix": true, "valorPendente": 7980, "cartao": "card-1" }""",
        )
        assertTrue(r.isPaused)
        assertTrue(r.podePagarPix)
        assertEquals(7980, r.valorPendente)
        assertEquals("card-1", r.cartao)
    }

    @Test
    fun `meu grupo do integrante com planoLinha`() {
        val d = ok<GroupDetail>(
            """{ "coGrupo": 123, "nome": "Família Silva", "tipo": "FAMILIA", "papel": "INTEGRANTE", "quantidadeIntegrantes": 3,
                 "programada": null,
                 "minhaLinha": { "msisdn": 5511988880000, "nome": null, "titular": false,
                   "plano": { "coPlano": 101, "nuPlano": "9001", "nome": "Plano Família 70GB", "valor": 59.9 },
                   "planoLinha": { "coPlano": 77, "nuPlano": "1234", "nome": "..." }, "planoFamilia": true, "dtInclusao": "..." } }""",
        )
        assertEquals(GroupRole.INTEGRANTE, d.papel)
        assertNull(d.programada)
        assertEquals("5511988880000", d.minhaLinha?.msisdn)
        assertEquals(77, d.minhaLinha?.planoLinha?.coPlano)
        assertEquals("9001", d.minhaLinha?.plano?.nuPlano)
    }

    @Test
    fun `vinculos`() {
        val l = ok<GroupLinks>(
            """{ "administrador": [ { "coGrupo": 123, "nome": "Família Silva", "tipo": "FAMILIA", "quantidadeIntegrantes": 3,
                   "valorTotal": 149.9, "programada": { "status": "ACTIVE" } } ],
                 "integrante": [ { "coGrupo": 456, "nome": "Amigos", "tipo": "GRUPO", "plano": { "coPlano": 88, "valor": 39.9 },
                   "proximaRenovacao": "2026-12-15T00:00:00Z" } ] }""",
        )
        assertEquals("123", l.administrador.single().coGrupo)
        assertEquals("456", l.integrante.single().coGrupo)
        assertEquals(88, l.integrante.single().plano?.coPlano)
    }

    @Test
    fun `recarga avulsa com itens`() {
        val r = ok<GroupRechargeResult>(
            """{ "paymentId": "pay_abc", "formaPagamento": "CARTAO", "status": "APROVADA", "valorTotal": 59.8,
                 "itens": [ { "msisdn": 5511912345678, "planoId": 44, "nuPlano": "0450", "noPlano": "Plano 15GB",
                   "valor": 29.9, "desconto": 0, "statusRecarga": "PENDENTE", "nsu": null } ] }""",
        )
        assertEquals("pay_abc", r.paymentId)
        assertEquals("PENDENTE", r.itens.single().statusRecarga)
        assertEquals("5511912345678", r.itens.single().msisdn)
        assertNull(r.itens.single().nsu)
    }

    @Test
    fun `historico de cobrancas`() {
        val h = ok<List<GroupCharge>>(
            """[ { "coPagamento": "pay_abc", "dtCobranca": "2026-12-07T13:00:00Z", "vlTotal": 59.8, "status": "completed",
                   "cartaoFinal": "4242", "itens": [ { "msisdn": 5511912345678, "coPlano": 44, "vlPlano": 29.9, "vlDesconto": 0,
                   "status": "recharge_done", "nsu": 123, "erro": null } ] } ]""",
        )
        assertEquals("pay_abc", h.single().coPagamento)
        assertEquals("recharge_done", h.single().itens.single().status)
        assertEquals("123", h.single().itens.single().nsu)
    }

    @Test
    fun `pix gerado e pix ja gerado`() {
        val first = ok<GroupPix>(
            """{ "pixId": "p1", "codigo": "000201", "qrCodeUrl": "https://x", "expiraEm": "2026-12-07T14:00:00.000Z",
                 "valor": 7980, "pixJaGerado": false }""",
        )
        assertEquals("000201", first.codigo)
        assertEquals(7980, first.valor)
        val again = ok<GroupPix>("""{ "pixId": "p1", "codigo": null, "qrCodeUrl": null, "valor": 7980, "pixJaGerado": true }""")
        assertTrue(again.pixJaGerado)
        assertNull(again.codigo)
        assertFalse(first.pixJaGerado)
    }

    @Test
    fun `idempotency key vai no header da recarga avulsa`() {
        val e = GroupEndpoint("spec-mobile/v1/grupos/1/recarga-avulsa", io.github.surfdevops.surfapikit.core.HttpMethod.Post, mapOf("x-idempotency-key" to "k1"))
        assertEquals("k1", e.headers["x-idempotency-key"])
        assertEquals("application/json", e.headers["Content-Type"])
    }
}
