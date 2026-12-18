package io.github.surfdevops.surfapikit.features.group

import io.github.surfdevops.surfapikit.SurfApiKit
import io.github.surfdevops.surfapikit.core.ApiError
import io.github.surfdevops.surfapikit.core.Endpoint
import io.github.surfdevops.surfapikit.core.HttpMethod
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

/*
 * Rotas de Grupo e Família do spec-mobile (`v1/grupos`). Todas recebem o `msisdn` de quem chama
 * (o número da sessão): na query nas consultas e exclusões, no corpo nas demais.
 *
 * Erro de negócio vem com HTTP 400 e o código em `erro`: decidir pelo `erro`, não pelo status HTTP.
 * Os do spec-mobile são 6xx ([GroupErrorCode]); as regras do combo-chips chegam como 4000 + código
 * (ex.: 4204, titular fora do Plano Família). Campos fora do contrato são recusados (erro 91).
 */

/** Códigos de erro do spec-mobile para Grupo e Família (contrato de 07/12/2026). */
object GroupErrorCode {
    const val NOT_FOUND = 601
    const val ONLY_OWNER = 602
    const val NOT_A_MEMBER = 603
    const val NO_RECURRENCE = 604
    const val RECURRENCE_OR_PIX_ERROR = 605
    const val NO_CARD = 606
    const val NUMBER_NOT_REGISTERED = 607
    const val UNAVAILABLE_FOR_OPERATOR = 608
    const val NOTHING_TO_PAY_WITH_PIX = 609
    /** O plano está fora do portfólio da linha. */
    const val PLAN_NOT_AVAILABLE = 610
    /** "Avisar titular": a renovação está em dia. */
    const val RENEWAL_UP_TO_DATE = 611
    /** "Avisar titular": já avisou nas últimas 24h. */
    const val OWNER_ALREADY_NOTIFIED = 612
    const val SERVICE_UNAVAILABLE = 698
    const val UNEXPECTED = 699
    const val PIX_ALREADY_PENDING = 303
    const val VALIDATION = 91
    const val NAME_IN_USE = 4172
    const val OWNER_CANNOT_LEAVE = 4174
    const val LINE_STATUS_NOT_ALLOWED = 4176
    const val ALREADY_IN_GROUP = 4177
    const val OTHER_OPERATOR = 4178
    const val ALREADY_IN_OTHER_GROUP = 4197
    const val MEMBER_LIMIT = 4201
    const val OWNER_NOT_IN_FAMILY_PLAN = 4204
    const val CARD_DECLINED = 4219
}

/** Envelope padrão do spec-mobile. */
@Serializable
data class GroupResponse<T>(
    val sucesso: Int,
    val transacao: String? = null,
    val descricao: String? = null,
    val resultado: T,
)

private const val BASE = "spec-mobile/v1/grupos"

internal data class GroupEndpoint(
    override val path: String,
    override val method: HttpMethod,
    private val extraHeaders: Map<String, String> = emptyMap(),
) : Endpoint {
    override val headers: Map<String, String>
        get() = mapOf("Content-Type" to "application/json", "Accept" to "application/json") + extraHeaders
}

private fun caller(msisdn: String) = mapOf<String, Any?>("msisdn" to msisdn)

// ─── Consultas ───────────────────────────────────────────────────────────────

/**
 * Se a operadora tem o Grupo e a Família habilitados (não depende da linha nem de login). Erro 698 é
 * falha momentânea: não significa desabilitado.
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupAvailability(coMvno: Int): GroupResponse<GroupAvailability> =
    client.send(GroupEndpoint("$BASE/disponibilidade", HttpMethod.Get), query = mapOf("coMvno" to coMvno))

/** "Grupos cadastrados": abas Administrador e Integrante. */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupLinks(msisdn: String): GroupResponse<GroupLinks> =
    client.send(GroupEndpoint("$BASE/vinculos/$msisdn", HttpMethod.Get))

/** "Meu grupo": visão do titular (integrantes e valores) ou do integrante (só a própria linha). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroup(msisdn: String, groupId: String): GroupResponse<GroupDetail> =
    client.send(GroupEndpoint("$BASE/$groupId", HttpMethod.Get), query = caller(msisdn))

/**
 * Regras da operadora para o tipo. Os `planosPermitidos` são os que a linha pode contratar: a de quem
 * chama ou, com [memberMsisdn], a do integrante (precisa ser da mesma operadora).
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupParameters(
    msisdn: String,
    type: GroupType = GroupType.GRUPO,
    memberMsisdn: String? = null,
): GroupResponse<GroupParameters> =
    client.send(
        GroupEndpoint("$BASE/parametros", HttpMethod.Get),
        query = buildMap {
            putAll(caller(msisdn))
            put("tipo", type.name)
            memberMsisdn?.let { put("msisdnIntegrante", it) }
        },
    )

/** Valida o número do integrante enquanto o titular digita (E7). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupEligibility(
    msisdn: String,
    memberMsisdn: String,
    type: GroupType = GroupType.GRUPO,
): GroupResponse<GroupEligibility> =
    client.send(
        GroupEndpoint("$BASE/elegibilidade/$memberMsisdn", HttpMethod.Get),
        query = caller(msisdn) + ("tipo" to type.name),
    )

// ─── Grupo e integrantes (só o titular, exceto sair) ─────────────────────────

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.createGroup(request: CreateGroupRequest): GroupResponse<GroupRecord> =
    client.send(GroupEndpoint(BASE, HttpMethod.Post), body = request)

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.renameGroup(groupId: String, request: RenameGroupRequest): GroupResponse<GroupRecord> =
    client.send(GroupEndpoint("$BASE/$groupId", HttpMethod.Patch), body = request)

/** Exclui o grupo e cancela a programada junto (E5). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.deleteGroup(msisdn: String, groupId: String) =
    client.sendVoid(GroupEndpoint("$BASE/$groupId", HttpMethod.Delete), query = caller(msisdn))

/** O integrante sai do grupo (E4). O titular não sai: exclui o grupo. */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.leaveGroup(msisdn: String, groupId: String) =
    client.sendVoid(GroupEndpoint("$BASE/$groupId/sair", HttpMethod.Post), body = CallerRequest(msisdn))

/**
 * O integrante avisa o titular por SMS que a renovação falhou ("Avisar titular"). Erros: 611 (a
 * renovação está em dia) e 612 (já avisou nas últimas 24h).
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.notifyGroupOwner(msisdn: String, groupId: String): GroupResponse<GroupOwnerNotice> =
    client.send(GroupEndpoint("$BASE/$groupId/avisar-titular", HttpMethod.Post), body = CallerRequest(msisdn))

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.addGroupMember(groupId: String, request: AddGroupMemberRequest): GroupResponse<GroupRecord> =
    client.send(GroupEndpoint("$BASE/$groupId/membros", HttpMethod.Post), body = request)

/** Plano de um integrante; vale na próxima programada (E3). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.changeGroupMemberPlan(
    groupId: String,
    memberMsisdn: String,
    request: ChangeGroupPlanRequest,
): GroupResponse<GroupRecord> =
    client.send(GroupEndpoint("$BASE/$groupId/membros/$memberMsisdn", HttpMethod.Patch), body = request)

/** "Mesmo plano para todos". */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.changeGroupPlanForAll(groupId: String, request: ChangeGroupPlanRequest): GroupResponse<GroupRecord> =
    client.send(GroupEndpoint("$BASE/$groupId/membros", HttpMethod.Patch), body = request)

/** O titular remove um integrante; vale na próxima programada (E3). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.removeGroupMember(msisdn: String, groupId: String, memberMsisdn: String) =
    client.sendVoid(GroupEndpoint("$BASE/$groupId/membros/$memberMsisdn", HttpMethod.Delete), query = caller(msisdn))

// ─── Recarga avulsa ──────────────────────────────────────────────────────────

/**
 * Recarga avulsa no cartão do titular (só Grupo, Q14). [idempotencyKey]: um UUID por intenção de
 * compra, REAPROVEITADO nas novas tentativas, para uma nova tentativa não cobrar duas vezes.
 * Cartão recusado = erro 4219.
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.rechargeGroup(
    groupId: String,
    request: GroupRechargeRequest,
    idempotencyKey: String,
): GroupResponse<GroupRechargeResult> =
    client.send(
        GroupEndpoint("$BASE/$groupId/recarga-avulsa", HttpMethod.Post, mapOf("x-idempotency-key" to idempotencyKey)),
        body = request,
    )

/**
 * Histórico de cobranças do grupo (programada e avulsa), só para o titular. Também é como se
 * acompanha a recarga avulsa: localizar `coPagamento == paymentId`.
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupHistory(
    msisdn: String,
    groupId: String,
    page: Int? = null,
    startDate: String? = null,
    endDate: String? = null,
): GroupResponse<List<GroupCharge>> =
    client.send(
        GroupEndpoint("$BASE/$groupId/historico", HttpMethod.Get),
        query = caller(msisdn) + listOfNotNull(
            page?.let { "pagina" to it },
            startDate?.let { "dtInicio" to it },
            endDate?.let { "dtFim" to it },
        ),
    )

/** Consumo de um integrante, visto pelo titular (E14): o `detalhe_consumo` que ele vê na própria home. */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupMemberConsumption(
    msisdn: String,
    groupId: String,
    memberMsisdn: String,
): GroupResponse<GroupConsumption> =
    client.send(GroupEndpoint("$BASE/$groupId/membros/$memberMsisdn/consumo", HttpMethod.Get), query = caller(msisdn))

// ─── Programada do grupo ─────────────────────────────────────────────────────

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupRecurrence(msisdn: String, groupId: String): GroupResponse<GroupRecurrence> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencia", HttpMethod.Get), query = caller(msisdn))

/** Integrantes que já têm programada individual: só informativo (R5/R14). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupConflictingRecurrences(
    msisdn: String,
    groupId: String,
): GroupResponse<List<GroupConflictingRecurrence>> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencias-conflitantes", HttpMethod.Get), query = caller(msisdn))

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.activateGroupRecurrence(
    groupId: String,
    request: ActivateGroupRecurrenceRequest,
): GroupResponse<GroupRecurrence> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencia", HttpMethod.Post), body = request)

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.changeGroupRecurrenceCard(
    groupId: String,
    request: ChangeGroupRecurrenceCardRequest,
): GroupResponse<GroupRecurrence> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencia/cartao", HttpMethod.Patch), body = request)

/**
 * Paga o mês recusado por PIX. Só oferecer com `programada.podePagarPix == true`. Com
 * `pixJaGerado` a resposta não traz o código: usar o guardado na primeira geração. 609 = nada a pagar.
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.payGroupRecurrenceWithPix(msisdn: String, groupId: String): GroupResponse<GroupPix> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencia/pix", HttpMethod.Post), body = CallerRequest(msisdn))

/** Cancela a programada do grupo sem excluir o grupo (responde 204, sem corpo). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.cancelGroupRecurrence(msisdn: String, groupId: String) =
    client.sendVoid(GroupEndpoint("$BASE/$groupId/recorrencia", HttpMethod.Delete), query = caller(msisdn))
