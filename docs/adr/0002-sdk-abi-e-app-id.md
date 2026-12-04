# ADR 0002 — SDK, ABI e applicationId

- Data: 2026-12-04
- Status: proposta (pendente de confirmação na unidade, Etapa 0)

## Contexto

A Etapa 0 (reconhecimento do dispositivo) exige acesso ADB à unidade TS18, ainda
indisponível. O dono instruiu tratar a unidade como uma multimídia Android
chinesa típica de marketplace (AliExpress), com **Android 10** confirmado.

## Decisão

Valores provisórios até a sonda real (`tools/device-probe.sh`):

- `minSdk = 26` (cobre Android 8.0+; a unidade roda API 29)
- `compileSdk = 36`, `targetSdk = 36`
- ABIs: `arm64-v8a` **e** `armeabi-v7a` — unidades Unisoc UIS8581A frequentemente
  rodam userspace de 32 bits mesmo com chip 64 bits; confirmar com
  `getprop ro.product.cpu.abilist` na Etapa 0.
- `applicationId = app.carlauncher` (provisório; o dono pode trocar antes do
  release — scripts e docs usam `{APP_ID}`).
- Ferramentas: AGP 8.13.2, Kotlin 2.2.21, KSP 2.2.21-2.0.5, Hilt 2.57.2,
  Gradle 8.14.x, JDK 17.
- Kotlin ficou em 2.2.x (não 2.4.x): o Hilt compatível com AGP 8.x
  (≤ 2.58) lê metadata Kotlin ≤ 2.2; Hilt ≥ 2.59 exige AGP 9, que por sua vez
  exigiria Compose BOM mais novo e `compileSdk` maior. Reavaliar quando o
  projeto migrar para AGP 9.

## Alternativas consideradas

- `minSdk = 29` (API do Android 10): descartado — reduziria compatibilidade sem
  ganho, já que a unidade é a única alvo.
- Somente `arm64-v8a`: descartado até confirmar a ABI real.

## Consequências

O app compila para as duas ABIs; quando o probe confirmar, remover a ABI
desnecessária reduz o tamanho do APK. `targetSdk 36` ativa requisitos de
serviços em primeiro plano (Etapa 10) — já previstos no plano.
