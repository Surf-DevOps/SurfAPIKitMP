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
 * Erro de negócio: HTTP 400 com o código em `erro` (decidir pelo código, não pelo status HTTP).
 * Os do próprio spec-mobile: 601 grupo ou linha não encontrado, 602 só o titular, 603 não faz
 * parte do grupo, 604 sem programada, 605 erro na programada/PIX, 606 titular sem cartão,
 * 607 número não cadastrado, 608 Grupo e Família indisponível para a operadora, 609 nada a pagar
 * por PIX, 303 PIX já pendente, 698 serviço indisponível, 699 erro inesperado. Os do combo-chips
 * chegam como 4000 + código (ex.: 4204 titular fora do Plano Família, 4219 pagamento recusado).
 */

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

/** "Grupos cadastrados": abas Administrador e Integrante. */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupLinks(msisdn: String): GroupResponse<GroupLinks> =
    client.send(GroupEndpoint("$BASE/vinculos/$msisdn", HttpMethod.Get))

/** "Meu grupo": visão do titular (integrantes e valores) ou do integrante (só a própria linha). */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroup(msisdn: String, groupId: String): GroupResponse<GroupDetail> =
    client.send(GroupEndpoint("$BASE/$groupId", HttpMethod.Get), query = caller(msisdn))

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupParameters(msisdn: String, type: GroupType = GroupType.GRUPO): GroupResponse<GroupParameters> =
    client.send(GroupEndpoint("$BASE/parametros", HttpMethod.Get), query = caller(msisdn) + ("tipo" to type.name))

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
 * Recarga avulsa no cartão do titular (só Grupo, Q14).
 *
 * [idempotencyKey] vai no header `x-idempotency-key`: gere UM UUID por compra (por exemplo, ao
 * abrir a tela de pagamento) e reaproveite nas novas tentativas da mesma compra, para uma nova
 * tentativa não cobrar duas vezes.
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

// ─── Programada do grupo ─────────────────────────────────────────────────────

@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.getGroupRecurrence(msisdn: String, groupId: String): GroupResponse<GroupRecurrence> =
    client.send(GroupEndpoint("$BASE/$groupId/recorrencia", HttpMethod.Get), query = caller(msisdn))

/**
 * Cancela a programada sem excluir o grupo (`DELETE v1/grupos/:id/recorrencia`, só o titular;
 * 204). O grupo continua, sem recorrência, e pode ganhar uma nova programada depois.
 */
@Throws(ApiError::class, CancellationException::class)
suspend fun SurfApiKit.cancelGroupRecurrence(msisdn: String, groupId: String) =
    client.sendVoid(GroupEndpoint("$BASE/$groupId/recorrencia", HttpMethod.Delete), query = caller(msisdn))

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
