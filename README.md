# SurfAPIKitMP

SDK Android da API Surf — em paridade com o `surfapikit-ios`.

Sem configurar nada no app: adicione a dependência e chame.

---

## Instalação (JitPack)

`settings.gradle.kts` do projeto:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

`build.gradle.kts` do módulo do app:

```kotlin
dependencies {
    implementation("com.github.Surf-DevOps.SurfAPIKitMP:shared:v7.0.0")
}
```

> **Atenção ao coordinate.** O `VERSION_NAME` atual é 4.0.3, mas o último
> artefato efetivamente publicado no JitPack é `v4.0.2` (mesmo conteúdo). Em
> 2026-08-12 o JitPack passou a responder `tagNotFound` para as tags `4.0.3` e
> `v4.0.3` mesmo existindo no GitHub — cache de refs do lado dele. Os aliases
> `4.0.1` e `4.0.2` (sem "v") também ficaram presos nesse estado e não se
> recuperam. Antes de trocar o pin, confirmar com
> `curl -sI https://jitpack.io/com/github/Surf-DevOps/SurfAPIKitMP/<versão>/SurfAPIKitMP-<versão>.pom`.

Permissões já vêm declaradas no `AndroidManifest.xml` da lib (INTERNET, ACCESS_NETWORK_STATE, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION). O `Context` é capturado automaticamente via `androidx.startup`.

---

## Uso

### Login + auth automática

```kotlin
import io.github.surfdevops.surfapikit.SurfApiKit
import io.github.surfdevops.surfapikit.features.authentication.login.*

val res = SurfApiKit.login(LoginRequest(nuDocumento = "...", dsPassword = "...", coMvno = 1))

// O endpoint responde HTTP 200 em dois formatos. Antes de validar a senha, o backend
// checa se o documento existe na base — se não existir, vem `sucesso = 1` com
// `resultado.documentoExiste = false` e SEM registros/selectionToken.
if (res.documentNotRegistered) {
    // documento não cadastrado: ofereça o cadastro
} else {
    val registros = res.resultado.registros.orEmpty()
    // segue para a seleção de linha
}
```

> **Breaking em 4.0.0** — `LoginSuccess.Resultado` teve os campos `nuDocumento`,
> `registros`, `selectionToken` e `tokenType` tornados **nullable** para acomodar a
> resposta "documento não cadastrado" (que antes estourava `ApiError.Decoding`).
> Use `documentNotRegistered` para distinguir os dois formatos.

O `accessToken`/`refreshToken` são salvos automaticamente (EncryptedSharedPreferences) e injetados como `Authorization: Bearer ...` em todas as próximas chamadas. **Refresh em 401 é automático** via plugin Auth do Ktor — você não precisa orquestrar nada.

### Trocar ambiente (opcional)

Por padrão usa produção. Pra staging:

```kotlin
SurfApiKit.configure(environment = ApiEnvironment.STAGING)
```

### LocationManager (DDD por GPS)

```kotlin
val result = LocationManager().requestDDD()
when (result) {
    is DDDResult.Found -> println("DDD: ${result.ddd}")
    DDDResult.NotFound -> /* alert: digite seu DDD */
    DDDResult.PermissionDenied -> /* alert: ative permissão */
    DDDResult.LocationUnavailable -> /* alert: ative localização */
}
```

### ViaCEP

```kotlin
val resp = ViaCEPClient.buscarCEP("01310-100")
println(resp.localidade) // São Paulo
```

### Cupons de Desconto

```kotlin
import io.github.surfdevops.surfapikit.features.coupons.validatecoupon.*
import io.github.surfdevops.surfapikit.features.payments.createpayment.*

// 1. Validar (preview - valores em REAIS)
val req = ValidateCouponRequest(
    idCupom = "PAGUEELEVE10",
    coMvno = 48,
    nuPlano = "100",
    vlRecarga = 50.0,
    nuDocumento = "12345678901"
)
val res = SurfApiKit.validateCoupon(req)
println("Desconto: R$ ${res.content.vlDescontoAplicado}")

// 2. Aplicar na Recarga (valor cheio em CENTAVOS)
val payReq = CreatePaymentRequest.cardPayment(
    coMsisdn = 5511999999999,
    cardId = "...",
    amount = 5000,
    nuPlano = "100",
    isRecurring = false,
    cupom = "PAGUEELEVE10"
)
val payRes = SurfApiKit.createPayment(payReq)
```

---

## Tratamento de erros

Todas as chamadas suspend lançam `ApiError`:

```kotlin
try {
    val res = SurfApiKit.login(req)
} catch (e: ApiError.Api) {
    // Erro estruturado da API (e.code, e.apiMessage)
} catch (e: ApiError.Server) {
    // HTTP 4xx/5xx
} catch (e: ApiError.Transport) {
    // Rede
} catch (e: ApiError.Decoding) {
    // Parsing
}
```

Em todos eles, `e.userDisplayMessage` traz uma string pronta pra alert ("Erro 42\nDescrição da API").

---

## Como release funciona

1. Crie uma tag `vX.Y.Z` no GitHub.
2. **JitPack** detecta a tag e compila o AAR sozinho. Android pronto na hora.

Você só precisa criar a tag. Nenhum passo manual.

---

## Changelog

- **v7.0.0** — Plano Família (spec-mobile `main`, 18/12/2026). **Quebra**: `getGroupMemberConsumption` devolve `GroupConsumption` (consumo do integrante com `detalhe_plano`: internet base e bônus de portabilidade) em vez do `ConsolidatedQuerySuccess.Resultado`; `GroupRecurrence.coPagamento` passa a ser opcional. Novidades: `getGroupAvailability` (Grupo e Família habilitados por operadora), `notifyGroupOwner` (`POST /v1/grupos/:id/avisar-titular`, `GroupOwnerNotice.sent`), `GroupDetail.titular` (`GroupOwner`, o integrante vê quem paga), `getGroupParameters(memberMsisdn)` e os códigos `PLAN_NOT_AVAILABLE` (610), `RENEWAL_UP_TO_DATE` (611) e `OWNER_ALREADY_NOTIFIED` (612).
- **v6.2.0** — Grupo e Família no contrato publicado pelo backend (spec-mobile `main`, 07/12/2026). **Quebra**: `GroupParameters.planoFamilia` e `planosPermitidos` passam a ser `GroupPlanRef` (`coPlano`, `nuPlano`, `nome`, `valor`) em vez do `nuPlano` em texto; `rechargeGroup` exige `idempotencyKey` (header `x-idempotency-key`, um UUID por compra). Novos campos: `GroupRecurrence.podePagarPix`/`valorPendente` (centavos), `GroupPlanRef.nuPlano`, `GroupMember.planoLinha`, `GroupRechargeResult.formaPagamento`/`itens` e `isApproved`/`isPending`/`isDeclined`. Rotas novas: `getGroupHistory` (9), `getGroupMemberConsumption` (14), `payGroupRecurrenceWithPix` (19) e `cancelGroupRecurrence` (21); `changeGroupRecurrenceCard` aceita `cobrarAgora`. `GroupParameters` aceita o plano como objeto ou como `nuPlano` em texto. Códigos de erro em `GroupErrorCode` (6xx, 303, 91 e 4xxx).
- **v6.1.0** — Recarga em Grupo e Família (rotas `spec-mobile/v1/grupos/*`, no formato da branch `feature/grupo-familia-rotas-app` do spec-mobile). Novo pacote `features/group`: `getGroupLinks`, `getGroup`, `getGroupParameters`, `getGroupEligibility`, `createGroup`, `renameGroup`, `deleteGroup`, `leaveGroup`, `addGroupMember`, `changeGroupMemberPlan`, `changeGroupPlanForAll`, `removeGroupMember`, `rechargeGroup`, `getGroupRecurrence`, `getGroupConflictingRecurrences`, `activateGroupRecurrence` e `changeGroupRecurrenceCard`, com o envelope `GroupResponse<T>`. Toda rota recebe o `msisdn` de quem chama; ids e planos são `coGrupo`/`coPlano` e os valores vêm em reais (`toCents()`). Sem mudança nas APIs existentes.
- **v6.0.0** — Ativação do chip `NOT USED` com compra do plano. Novo `createCustomerV4(CreateCustomerV4Request)` com `nuPlano`, `card` (cartão aberto; o backend cobra e tokeniza) e `isRecurring`; `CreateCustomerSuccess.resultado.recargaProgramada` opcional; `CreateCustomerV4Error` ganha 159 a 164. Novo `getActivationCatalog(nuIccid)` (`GET spec-mobile/v4/customer/catalogo-ativacao`, sem token), com o mesmo modelo do catálogo. Log HTTP agora é configurável em `SurfApiKit.configure(httpLogLevel=)`, **desligado por padrão**, e mascara cartão, CVV, senha, PIN/PUK, tokens e os headers `Authorization`/`token`/`Cookie`. **Breaking:** `ConsolidatedQuerySuccess...detalhePlano` e `ValidateSessionSuccess...detalhePlano` passam a ser nullable (vêm `null` enquanto o plano de uma linha recém-ativada não entra), e o log HTTP deixa de sair em BODY por padrão (antes vazava dados sensíveis até em release; ligue `HttpLogLevel.BODY` só em debug).
- **v5.2.1** — `AppInfo.appVersion` agora extrai só o prefixo `X.Y.Z` do `versionName`. Builds debug têm `versionNameSuffix` (ex. `"1.1.0-debug"`), e esse valor crú quebrava a validação estrita de SemVer do backend em `POST avaliacao/exibicao` (400 `VALIDACAO_INVALIDA`), fazendo a Jornada de Avaliação nunca exibir a tela em debug mesmo com elegibilidade `true`.
- **v5.2.0** — `CreatePaymentRequest` ganha `installments: Int?` (1 a 12) e `installmentType: InstallmentType?` (hoje só `WITHOUT_INTEREST`) para `POST v2/payments`. Backend valida `installments` contra o máximo do plano (`CatalogSuccess.CustomerResult.parcelas`) e rejeita (erro 208) se vier maior, ou se `isRecurring == true` junto. `installmentType` obrigatório quando `installments > 1`.
- **v5.1.0** — Novo `createCustomerV4` (`POST spec-mobile/v4/customer/create-customer`) para o chip `NOT USED`: ativa a linha e cria o cliente na mesma chamada, com o mesmo body do v3. A resposta de sucesso segue a do v3 até o backend confirmar o formato. Erros conhecidos em `CreateCustomerV4Error` (150 ICCID não encontrado, 153 DDD divergente, 156 falha na ativação). Sem mudança no `createCustomer` v3.
- **v5.0.0** — Novo `GET spec-mobile/v2/customer/perfil` (`CustomerProfileEndpoint`/`getCustomerProfile`): consulta se um CPF é beneficiário (ESTUDANTE/PROFESSOR/COLABORADOR), independente do `validate-purchase`. **Breaking:** `SimPurchaseResultado.noPerfil` (adicionado na v4.6.0) é removido — o perfil do beneficiário agora vem exclusivamente do novo `customer/perfil`.
- **v4.7.3** — `consulta-iccid`: aceita o retorno do chip `NOT USED` — envelope com `transacao` (em vez de `nuTransacao`) e sem `mensagem` (vira `""`), e `stBloqueioChip`/`stPortin` como `"SIM"`/`"NAO"` (normalizados para 1/0). Sem mudança de API.
- **v4.7.2** — Reverte a v4.7.1: `validate-purchase` continua em `spec-mobile/v2/customer/validate-purchase`. A v3 de 19/10/2026 é do `POST /v3/customer/login` (login por `nuMsisdn`), não dessa rota — confirmado pela collection Postman do backend.
- **v4.7.1** — `ValidateSimPurchaseEndpoint` migrado de `spec-mobile/v2/customer/validate-purchase` para `spec-mobile/v3/customer/validate-purchase` (revertido na v4.7.2 — rota v3 não existe, mudança equivocada).
- **v4.7.0** — Jornada de Avaliação no contrato real do spec-mobile (PR #2): `POST exibicao` manda `coRecarga`, `plataforma` e `versaoApp` (sai `origem`); respostas de exibição, responder, dispensar e loja trazem `resultado.idAvaliacao` (`id` segue aceito, deprecated), mais `reaproveitada` e `convidarAvaliarLoja`; `AvaliacaoErro` documenta os status HTTP. Inclui tudo da v4.6.0. A tag v4.5.0 (só a branch, sem o `noPerfil`) fica superada por esta.
- **v4.6.0** — `ValidateSimPurchaseSuccess.resultado` ganhou `noPerfil: String?` (`"ESTUDANTE"`/`"PROFESSOR"`/`null`), espelhando a rota `GET /v2/customer/validate-purchase` do backend (commit `71f60e8`, 19/10/2026). `null` cobre CPF não beneficiário, perfil ambíguo ou falha na consulta (falha-soft).

## Estrutura

```
shared/
└── src/main/          # Biblioteca Android (Ktor, kotlinx.serialization)
    ├── kotlin/io/github/surfdevops/surfapikit/
    │   ├── core/      # ApiClient, Endpoint, ApiError, TokenStore (EncryptedSharedPreferences), LoadState
    │   ├── config/    # ApiEnvironment (prod default)
    │   ├── locations/ # LocationManager (FusedLocationProvider) + DDDResolver
    │   ├── platform/  # AppInfo, AppContextHolder (androidx.startup)
    │   └── features/  # auth, cards, catalog, compreganhe, config, consult, coupons, customer,
    │                  # dreamshaper, mandouganhou, payments, portability, recharge,
    │                  # s3, schedule, viacep
    └── AndroidManifest.xml
```
