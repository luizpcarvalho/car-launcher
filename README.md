# Car Launcher

Launcher automotivo Android com navegação offline para o Brasil.
App pessoal, uso em unidade multimídia TS18 (Unisoc UIS8581A, Android 10).

> Plano completo: `docs/specs/task-car-launcher.md` (Etapas 0–14).
> Estado atual: **Etapa 2 — Launcher base**.

## Requisitos

- JDK 17
- Android SDK (platform `android-36`, build-tools `36.0.0`)
- `ANDROID_HOME` ou `local.properties` com `sdk.dir=...`

## Build

```sh
./gradlew build          # compila, roda lint, detekt, ktlint e testes
./gradlew installOnlineDebug    # variante única; rede usada só na atualização inicial do clima
```

Existe apenas a variante `online`, com atualização opcional do cache Open-Meteo
nos primeiros cinco minutos após o boot. Depois de uma atualização bem-sucedida,
novas consultas são encerradas até o próximo boot. `verifyNoTelemetry` falha se
houver dependência de analytics/ads/crash
reporting (RNF-05).

## Estrutura

```
app/                  # Application, MainActivity, Activity HOME, DI raiz
core/model/           # Kotlin/JVM puro: GeoFix, Route, Place, contratos
core/common/          # Kotlin/JVM puro: geo-math, normalização
core/data/            # Room, DataStore, repositórios
core/location/        # LocationSource (sistema, replay, simulado)
core/ui/              # Tema para carro, componentes >= 56 dp
feature/*             # launcher, dashboard, media, map, routing, search, navigation, settings
tools/device-probe.sh # sonda ADB da unidade (Etapa 0)
tools/emulator-setup.sh # cria os AVDs de teste (ver docs/emulador.md)
tools/data-pipeline/  # pipeline de dados offline (Etapa 6)
docs/                 # ADRs, perfil do dispositivo, riscos, bloqueios
```

## Documentação

- `docs/emulador.md` — AVDs de teste e como usá-los como "unidade"
- `docs/device-profile.md` — perfil assumido da unidade (sonda pendente)
- `docs/recuperacao.md` — como voltar ao launcher original
- `docs/riscos.md` — matriz de riscos R1–R15
- `docs/testes-no-carro.md` — checklist de validação na unidade
- `docs/BLOQUEIOS.md` — bloqueios registrados
- `docs/adr/` — decisões de arquitetura
- `AGENTS.md` — regras de trabalho para o agente

## Licenças e atribuições

O app usa dados OpenStreetMap (ODbL), tiles Protomaps/PMTiles, MapLibre,
Valhalla e (se adotado) Ferrostar. A tela "Sobre" listará todas as
atribuições quando implementada (regra 11 do plano).
