package io.github.surfdevops.surfapikit.features.group

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/*
 * Grupo de Recarga / Plano Família: rotas `spec-mobile/v1/grupos/...`.
 *
 * Os formatos seguem as rotas reais do spec-mobile (módulo `grupos`, branch
 * `feature/grupo-familia-rotas-app`, de 01/12/2026) e o documento "Recarga Grupo/Família —
 * Comunicação entre Aplicações".
 *
 * Regras que valem para todo o pacote:
 *  - toda rota recebe o `msisdn` de quem chama (o número da sessão). É por ele que o spec-mobile
 *    decide se a pessoa é titular ou integrante;
 *  - o id do grupo é o `coGrupo` (numérico) e o plano é o `coPlano` do catálogo;
 *  - valores vêm em REAIS (`Double`), como o combo-chips devolve. Use [toCents] para exibir;
 *  - total, economia e quantidades são calculados no backend: o app só exibe.
 */

/** Aceita número ou texto no JSON e devolve texto (o combo-chips manda `msisdn` como número). */
internal object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
    override fun deserialize(decoder: Decoder): String =
        (decoder as? JsonDecoder)?.decodeJsonElement()?.let { (it as? JsonPrimitive)?.content }
            ?: decoder.decodeString()
}

/** Reais → centavos, para os formatadores do app. */
fun Double?.toCents(): Int? = this?.let { (it * 100).roundToInt() }

@Serializable
enum class GroupType { GRUPO, FAMILIA }

/** Papel de quem consulta: o titular gerencia; o integrante só vê a própria linha e pode sair (E4, E12). */
@Serializable
enum class GroupRole { TITULAR, INTEGRANTE }

/**
 * Resumo da programada do grupo, como o recurrence-engine devolve.
 * [status] vem cru do motor (ex.: ACTIVE, PAUSED, SUSPENDED, CANCELLED).
 */
@Serializable
data class GroupRecurrence(
    val status: String,
    val proximaRecarga: String? = null,
    /** Dia fixo do mês (E20). */
    val diaCobranca: Int? = null,
    val tentativas: Int = 0,
    /** Cobrança do mês recusada: mostrar "Pagar com PIX" só quando `true` (rota 19). */
    val podePagarPix: Boolean = false,
    /** Valor em aberto do mês, em CENTAVOS (diferente dos demais valores, que vêm em reais). */
    val valorPendente: Int? = null,
    /** Só em `GET :id/recorrencia`: id do cartão. */
    val cartao: String? = null,
) {
    val isActive: Boolean get() = status.uppercase() in setOf("ACTIVE", "ATIVA")
    /** Cobrança recusada até esgotar as tentativas: volta a valer com a troca de cartão (CT8). */
    val isPaused: Boolean get() = status.uppercase() in setOf("PAUSED", "SUSPENDED", "PAUSADA")
}

/** Aba "Administrador" de `GET vinculos/:msisdn`. */
@Serializable
data class GroupAdminSummary(
    @Serializable(with = FlexibleStringSerializer::class) val coGrupo: String,
    val nome: String,
    val tipo: GroupType = GroupType.GRUPO,
    val quantidadeIntegrantes: Int = 0,
    val valorTotal: Double? = null,
    val programada: GroupRecurrence? = null,
)

@Serializable
data class GroupPlanRef(
    val coPlano: Int? = null,
    val nuPlano: String? = null,
    val nome: String? = null,
    val valor: Double? = null,
)

/** Aba "Integrante" de `GET vinculos/:msisdn`: a própria linha no grupo, sem os outros membros (E12). */
@Serializable
data class GroupMemberSummary(
    @Serializable(with = FlexibleStringSerializer::class) val coGrupo: String,
    val nome: String,
    val tipo: GroupType = GroupType.GRUPO,
    val plano: GroupPlanRef? = null,
    val proximaRenovacao: String? = null,
)

@Serializable
data class GroupLinks(
    val administrador: List<GroupAdminSummary> = emptyList(),
    val integrante: List<GroupMemberSummary> = emptyList(),
)

/** Integrante no detalhe do grupo. [nome] vem do cadastro do cliente (E1) e é `null` sem cadastro. */
@Serializable
data class GroupMember(
    @Serializable(with = FlexibleStringSerializer::class) val msisdn: String,
    val nome: String? = null,
    val titular: Boolean = false,
    /** Plano da linha no grupo: o que a programada cobra. */
    val plano: GroupPlanRef? = null,
    /** Plano atual da linha, fora do grupo. Só informativo. */
    val planoLinha: GroupPlanRef? = null,
    val planoFamilia: Boolean = false,
    val dtInclusao: String? = null,
)

/** Valores para exibição (mesma regra do handler que cobra). */
@Serializable
data class GroupValues(
    val total: Double,
    val economia: Double = 0.0,
    val linhasNaFaixa: Int = 0,
    val valorPorLinhaFaixa: Double? = null,
)

/**
 * `GET :id`. Titular e integrante veem o grupo inteiro: [titular], [integrantes] e [valores] (decisão do
 * produto de 17/12, substitui a E12). [cartaoProgramada] vem só para o titular; [minhaLinha], só para o
 * integrante.
 */
@Serializable
data class GroupDetail(
    @Serializable(with = FlexibleStringSerializer::class) val coGrupo: String,
    val nome: String,
    val tipo: GroupType = GroupType.GRUPO,
    val papel: GroupRole,
    val quantidadeIntegrantes: Int = 0,
    val programada: GroupRecurrence? = null,
    val cartaoProgramada: String? = null,
    val valores: GroupValues? = null,
    val integrantes: List<GroupMember> = emptyList(),
    val minhaLinha: GroupMember? = null,
    val titular: GroupOwner? = null,
)

/** Quem administra o grupo, para os dois papéis. [nome] vem do cadastro do cliente e pode faltar. */
@Serializable
data class GroupOwner(
    @Serializable(with = FlexibleStringSerializer::class) val msisdn: String? = null,
    val nome: String? = null,
)

@Serializable
data class GroupTier(val linhas: Int, val total: Double, val valorPorLinha: Double? = null)

/**
 * R16: na Família, se quem chama pode criar uma (o titular precisa estar no Plano Família 70GB).
 * [motivo]: `null`, `PLANO_NAO_VERIFICADO` (pode criar), `PLANO_TITULAR_NAO_ELEGIVEL` ou `PLANO_TITULAR_VENCIDO`.
 */
@Serializable
data class GroupCreatorCheck(val podeCriar: Boolean = true, val motivo: String? = null) {
    companion object {
        const val PLAN_NOT_VERIFIED = "PLANO_NAO_VERIFICADO"
        const val PLAN_NOT_ELIGIBLE = "PLANO_TITULAR_NAO_ELEGIVEL"
        const val PLAN_EXPIRED = "PLANO_TITULAR_VENCIDO"
    }
}

/**
 * Aceita o plano como objeto `{ coPlano, nuPlano, nome, valor }` (contrato atual do spec-mobile) ou
 * como o `nuPlano` em texto (formato antigo do CT7), para não quebrar a tela se o backend variar.
 */
internal object GroupPlanRefLenientSerializer : KSerializer<GroupPlanRef> {
    override val descriptor: SerialDescriptor = GroupPlanRef.serializer().descriptor
    override fun serialize(encoder: Encoder, value: GroupPlanRef) = GroupPlanRef.serializer().serialize(encoder, value)
    override fun deserialize(decoder: Decoder): GroupPlanRef {
        val json = decoder as? JsonDecoder ?: return GroupPlanRef.serializer().deserialize(decoder)
        val element = json.decodeJsonElement()
        return if (element is JsonPrimitive) GroupPlanRef(nuPlano = element.content)
        else json.json.decodeFromJsonElement(GroupPlanRef.serializer(), element)
    }
}

/** `GET parametros?tipo=`: limite, planos permitidos e faixas (CT7). */
@Serializable
data class GroupParameters(
    val tipo: GroupType = GroupType.GRUPO,
    val limiteIntegrantes: Int,
    /** O Plano Família (`coPlano`, `nuPlano`, nome e valor em reais). */
    @Serializable(with = GroupPlanRefLenientSerializer::class)
    val planoFamilia: GroupPlanRef? = null,
    /** Planos permitidos no grupo. Franquia e demais detalhes vêm do catálogo da linha. */
    val planosPermitidos: List<@Serializable(with = GroupPlanRefLenientSerializer::class) GroupPlanRef> = emptyList(),
    val faixas: List<GroupTier> = emptyList(),
    val planosTitularExigidos: List<String> = emptyList(),
    val titular: GroupCreatorCheck? = null,
)

/**
 * `GET elegibilidade/:msisdnIntegrante`. O spec-mobile aproxima pelo combo-chips; limite, status da
 * linha e plano só são conferidos ao salvar.
 * [motivo]: `NUMERO_NAO_PERTENCE_A_OPERADORA` ou `JA_EM_OUTRO_GRUPO_DO_TIPO`.
 */
@Serializable
data class GroupEligibility(val elegivel: Boolean, val motivo: String? = null) {
    companion object {
        const val OTHER_OPERATOR = "NUMERO_NAO_PERTENCE_A_OPERADORA"
        const val ALREADY_IN_GROUP = "JA_EM_OUTRO_GRUPO_DO_TIPO"
    }
}

/** Grupo como o combo-chips devolve depois de criar, renomear, incluir ou trocar plano. */
@Serializable
data class GroupRecord(
    @Serializable(with = FlexibleStringSerializer::class) val coGrupo: String,
    val noGrupo: String? = null,
)

@Serializable
data class GroupMemberInput(val msisdn: String, val coPlano: Int? = null)

/**
 * `POST v1/grupos`. [incluirTitular] só vale no Grupo (na Família o titular é sempre integrante).
 * Plano ausente = plano padrão (Família: Plano Família; Grupo: o permitido mais barato).
 */
@Serializable
data class CreateGroupRequest(
    val msisdn: String,
    val tipo: GroupType,
    val nome: String,
    val incluirTitular: Boolean? = null,
    val coPlanoTitular: Int? = null,
    val integrantes: List<GroupMemberInput>,
)

@Serializable
data class CallerRequest(val msisdn: String)

@Serializable
data class RenameGroupRequest(val msisdn: String, val nome: String)

@Serializable
data class AddGroupMemberRequest(val msisdn: String, val integrante: GroupMemberInput)

/** Troca de plano (um integrante ou todos); vale na próxima programada (E3). */
@Serializable
data class ChangeGroupPlanRequest(val msisdn: String, val coPlano: Int)

@Serializable
data class GroupRechargeItem(val msisdn: String, val coPlano: Int? = null)

/**
 * `POST :id/recarga-avulsa`: só Grupo, só cartão (Q14). Não troca o plano da programada (R2).
 * Cupom (E8) e PIX ainda não existem no backend.
 */
@Serializable
data class GroupRechargeRequest(
    val msisdn: String,
    val cardId: String,
    val itens: List<GroupRechargeItem>,
)

/**
 * Resposta da recarga avulsa. [status]: `APROVADA`, `RECUSADA` ou `AGUARDANDO_PAGAMENTO`.
 * Acompanhar cada linha pelo histórico (rota 9), localizando `coPagamento == paymentId`.
 */
@Serializable
data class GroupRechargeResult(
    @Serializable(with = FlexibleStringSerializer::class) val paymentId: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val coPagamento: String? = null,
    val formaPagamento: String? = null,
    val status: String? = null,
    val valorTotal: Double? = null,
    val itens: List<GroupRechargeResultItem> = emptyList(),
) {
    val isApproved: Boolean get() = status.equals("APROVADA", ignoreCase = true)
    val isPending: Boolean get() = status.equals("AGUARDANDO_PAGAMENTO", ignoreCase = true)
    val isDeclined: Boolean get() = status.equals("RECUSADA", ignoreCase = true)
}

/** [statusRecarga]: `PENDENTE`, `EM_PROCESSAMENTO`, `REALIZADA`, `FALHOU` ou `NAO_REALIZADA`. */
@Serializable
data class GroupRechargeResultItem(
    @Serializable(with = FlexibleStringSerializer::class) val msisdn: String,
    val planoId: Int? = null,
    val nuPlano: String? = null,
    val noPlano: String? = null,
    val valor: Double? = null,
    val desconto: Double? = null,
    val statusRecarga: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val nsu: String? = null,
)

/** Item de `GET :id/historico`: uma cobrança (programada ou avulsa) do grupo. Valores em reais. */
@Serializable
data class GroupCharge(
    @Serializable(with = FlexibleStringSerializer::class) val coPagamento: String? = null,
    val dtCobranca: String? = null,
    val vlTotal: Double? = null,
    val status: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val cartaoFinal: String? = null,
    val itens: List<GroupChargeItem> = emptyList(),
) {
    /** O cartão não aprovou: nada foi cobrado. A recusa vem no status da cobrança ou no de cada linha. */
    val isDeclined: Boolean
        get() = status.equals(CHARGE_DECLINED, ignoreCase = true) ||
            itens.isNotEmpty() && itens.all { it.status.equals(CHARGE_DECLINED, ignoreCase = true) }
}

/** [status] por linha: `pending`, `processing`, `recharge_done`, `recharge_failed` ou `charge_declined`. */
@Serializable
data class GroupChargeItem(
    @Serializable(with = FlexibleStringSerializer::class) val msisdn: String,
    val coPlano: Int? = null,
    val vlPlano: Double? = null,
    val vlDesconto: Double? = null,
    val status: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val nsu: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val erro: String? = null,
)

/**
 * `POST :id/recorrencia/pix`. [valor] em CENTAVOS. Com [pixJaGerado] = `true` já existe um PIX válido
 * e [codigo]/[qrCodeUrl] vêm `null`: o app precisa guardar o código da primeira geração.
 */
@Serializable
data class GroupPix(
    val pixId: String? = null,
    val codigo: String? = null,
    val qrCodeUrl: String? = null,
    val expiraEm: String? = null,
    val valor: Int? = null,
    val pixJaGerado: Boolean = false,
)

/**
 * `POST :id/recorrencia` (E20, mesma regra da individual):
 *  - sem [diaCobranca]: cobra e recarrega na hora, e hoje vira o dia fixo;
 *  - com [diaCobranca] (só Grupo): a primeira cobrança fica para esse dia, que vira o dia fixo.
 * A Família sempre ativa no dia.
 */
@Serializable
data class ActivateGroupRecurrenceRequest(
    val msisdn: String,
    val cardId: String,
    val diaCobranca: Int? = null,
    val cobrarAgora: Boolean? = null,
)

/** Troca o cartão e reativa a programada pausada. [cobrarAgora] = "Trocar cartão e renovar" (E19). */
@Serializable
data class ChangeGroupRecurrenceCardRequest(val msisdn: String, val cardId: String, val cobrarAgora: Boolean? = null)

/**
 * Item de `GET :id/recorrencias-conflitantes`: integrante que já tem programada individual. Só
 * informativo: a linha entra na programada do grupo mesmo assim e fica com as duas (R5/R14).
 */
@Serializable
data class GroupConflictingRecurrence(
    @Serializable(with = FlexibleStringSerializer::class) val msisdn: String,
    val strategy_type: String? = null,
    val status: String? = null,
)

// Fora da classe: um `companion` privado numa @Serializable derruba a leitura no Android (IllegalAccessError).
private const val CHARGE_DECLINED = "charge_declined"

/**
 * `GET :id/membros/:msisdn/consumo`: mesmo formato do `detalhe_consumo` da home. Dados em MB e voz em
 * minutos; os campos `consumo*` são o que RESTA da franquia, e os `*Atribuido`, o total.
 */
@Serializable
data class GroupConsumption(
    val qtVozAtribuido: Double? = null,
    val consumoVoz: Double? = null,
    val qtDadoAtribuido: Double? = null,
    val consumoDado: Double? = null,
    val qtSmsAtribuido: Double? = null,
    val consumoSms: Double? = null,
    val dtPlano: String? = null,
    val dtExpiracao: String? = null,
    /** Plano atual da linha, igual ao da home: separa a internet do plano do bônus de portabilidade. */
    @SerialName("detalhe_plano") val detalhePlano: GroupLinePlan? = null,
) {
    /** A linha não tem saldo para mostrar (nunca recarregou, por exemplo). */
    val isEmpty: Boolean get() = consumoDado == null && consumoVoz == null && consumoSms == null
}

/** `detalhe_plano` do consumo do integrante: franquias do plano e os bônus (MB, minutos, SMS). */
@Serializable
data class GroupLinePlan(
    val noPlano: String? = null,
    val nuPlano: String? = null,
    val qtDado: Double? = null,
    val dadoPortabilidade: Int? = null,
    val vozPortabilidade: Int? = null,
    val smsPortabilidade: Int? = null,
    val dadoRecorrencia: Int? = null,
)

/** Resposta de `POST :id/avisar-titular`. */
@Serializable
data class GroupOwnerNotice(val sent: Boolean = false)

/** Um dos fluxos em `GET disponibilidade`. [motivo]: `SEM_PARAMETRIZACAO` quando desabilitado. */
@Serializable
data class GroupFlowAvailability(val habilitado: Boolean, val motivo: String? = null)

/** `GET disponibilidade?coMvno=`: os fluxos habilitados na operadora. */
@Serializable
data class GroupAvailability(
    val coMvno: Int? = null,
    val grupo: GroupFlowAvailability,
    val familia: GroupFlowAvailability,
)
