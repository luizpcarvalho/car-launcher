# Changelog

## [0.1.0] — 2026-12-04 — Etapa 1: Fundação

### Adicionado
- Projeto Gradle multi-módulo (Kotlin DSL + version catalog) com os 14 módulos
  do plano: `app`, `core:{model,common,data,location,ui}`, `feature:{launcher,
  dashboard,media,map,routing,search,navigation,settings}`.
- Contratos em `core:model` (GeoFix, GpsStatus, LocationSource, RoutingEngine,
  PlaceSearch, MapPackRepository) + fakes de teste reutilizáveis.
- `core:common`: GeoMath, conversão de unidades, normalização de texto para busca.
- `core:ui`: tema Material 3 para carro (claro/escuro, tipografia grande) e
  componentes `CarCard`, `CarPrimaryButton`, `CarSecondaryButton`, `CarIconButton`
  com alvo mínimo de 56 dp.
- Flavors `offline` (sem `INTERNET`) e `online` (só clima); task
  `verifyOfflineManifest` garante RNF-01; `verifyNoTelemetry` garante RNF-05.
- ktlint, detekt, Kover, StrictMode (debug), CI GitHub Actions.
- `tools/device-probe.sh` (sonda ADB), `tools/data-pipeline/` (stub da Etapa 6).
- Docs: `device-profile.md` (assumido), `recuperacao.md`, `riscos.md`,
  `testes-no-carro.md`, `BLOQUEIOS.md`, ADRs 0001 e 0002.
