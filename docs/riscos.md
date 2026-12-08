# Matriz de riscos

> Espelho da seção 8 do plano, com o status de validação de cada risco.
> Status: `PENDENTE` (ainda não validado) · `PASS`/`FAIL` (spike) ·
> `OBSOLETO` (risco do stack anterior, removido na branch
> `feat/organic-maps` — ver ADR 0009) · `PARCIAL`.
>
> **Stack atual:** Organic Maps SDK 0.3.1 (`io.github.fred-apina`) cobre
> mapa + busca offline + rota + navegação turn-by-turn. Não há mais
> MapLibre, TomTom, Valhalla, Ferrostar nem serviço de navegação em
> foreground (ver ADR 0009).

| ID | Risco | Prob. | Impacto | Mitigação | Etapa | Status |
|----|-------|-------|---------|-----------|-------|--------|
| R1 | `valhalla-mobile` não carrega/roda na ABI ou versão do Android | Média | Alto | Spike S2; fallback A→D | 0 | OBSOLETO (stack removido; equivalente OM é R16) |
| R2 | MapLibre + PMTiles lento ou instável no chip | Baixa/Média | Alto | Spike S3; reduzir zoom máx. | 0, 7 | OBSOLETO (render OM coberto por R17) |
| R3 | Sem voz TTS pt-BR offline na ROM | Média→Alta | Médio | Spike S4; motor/voz; plano B | 0, 10 | MUDOU → R18 (OM não tem TTS; navegação é visual) |
| R4 | ROM sem tela de acesso a notificações | Média | Médio | `adb shell cmd notification allow_listener …` | 0, 3 | PENDENTE 🧑 |
| R5 | Localização simulada indisponível na unidade | Média | Baixo | `SimulatedRouteSource` + emulador | 0, 4 | PENDENTE 🧑 |
| R6 | Tiles Valhalla incompatíveis com a versão embarcada | Média | Alto | Mesma versão no Docker; verify_pack | 6, 8 | OBSOLETO → dados OM cobertos por R19 |
| R7 | Memória insuficiente em rotas/regiões grandes | Média | Médio | Medir no aparelho; limitar escopo de regiões | mapa/nav | PENDENTE 🧑 (motor nativo OM) |
| R8 | ROM mata a navegação em background/tela apagada | Média→Alta (ROM genérica) | Alto | ~~Serviço em 1º plano~~ removido com o Ferrostar; hoje a navegação vive na `MainActivity` — validar comportamento ao bloquear/trocar de app | nav | PENDENTE 🧑 (agravado: sem foreground service) |
| R9 | Sensores (bússola/IMU) ausentes ou ruidosos | Alta | Baixo | Esconder medidores sem sensor; filtros | 0, 5 | PENDENTE 🧑 |
| R10 | Launcher com bug deixa a unidade inutilizável | Baixa | Muito alto | Modo de segurança + `docs/recuperacao.md` | 0, 2, 12 | PARCIAL (procedimento pronto; falta validar na unidade 🧑) |
| R11 | Dados OSM esparsos (endereços, limites de velocidade) | Alta | Médio | OM busca offline; esconder limite quando ausente | mapa/busca | PENDENTE 🧑 (qualidade da busca OM vs. TomTom a validar) |
| R12 | Mudança de API/abandono de biblioteca de mapas | Média | Médio | Versões fixadas; ADR; fallback | — | MUDOU → R20 (AAR reempacotado de mantenedor único) |
| R13 | R8/ProGuard quebra JNI/libs nativas | Média | Alto | Regras keep; testar APK release | 14 | PENDENTE 🧑 (libs nativas do OM) |
| R14 | `targetSdk 36` exige `FOREGROUND_SERVICE_LOCATION` | — | — | — | 10 | OBSOLETO (não há serviço em foreground; permissão não declarada) |
| R15 | ~~KSP com Kotlin~~ | — | — | Kotlin 2.2.21 + KSP 2.2.21-2.0.5 (ADR 0002) | 1 | Fechado |

## Riscos da stack Organic Maps (branch `feat/organic-maps`)

| ID | Risco | Prob. | Impacto | Mitigação | Status |
|----|-------|-------|---------|-----------|--------|
| R16 | OM SDK não carrega na ABI/Android da TS18 (libs nativas; ABI da unidade ainda desconhecida — ver `docs/device-profile.md`) | Média | Alto | Validar na unidade; se falhar, registrar em `docs/BLOQUEIOS.md` e reavaliar motor (ADR 0009) | PENDENTE 🧑 |
| R17 | Render/busca/rota OM abaixo das metas RNF-03 no Unisoc UIS8581A | Média | Alto | Medir no carro (checklist de `testes-no-carro.md`); reduzir detalhes de estilo se preciso | PENDENTE 🧑 |
| R18 | Navegação OM **sem voz** (TTS removido com o Ferrostar); TTS do sistema da TS18 **quebra** (engines de fábrica crasham nas configurações) | Certa | Médio | **Implementado:** `OmTurnSpeaker` embarca sherpa-onnx 2.0.3 + Piper `pt_BR-faber-medium-int8` + piper-phonemize (AARs em `third_party/maven`, ~85 MB a mais no APK). Anúncios via `nativeGenerateNotifications`, PCM via `AudioTrack` com audio focus — zero dependência do TTS do sistema, funciona offline | PENDENTE 🧑 (validar voz/inteligibilidade na unidade) |
| R19 | Região OM desatualizada ou incompatível com o SDK 0.3.1 | Média | Médio | Catálogo fixado em 260714; app exibe versão dos dados e tem atualização em massa; validar fluxo completo na unidade | PENDENTE 🧑 |
| R20 | `organicmaps-sdk` é AAR reempacotado de mantenedor único (`io.github.fred-apina`, v0.3.1) — risco de supply chain e abandono | Média | Médio | Versão fixada no catalog; se upstream mudar/quebrar, registrar ADR e avaliar fork/motor alternativo | Monitorar |
| R21 | Variante `offline` remove `INTERNET` no merge, mas o OM SDK a declara — download/atualização de regiões pode falhar em runtime | Média | Médio | Confirmar mecanismo do `MapManager` (se usar `DownloadManager` do sistema pode funcionar; HTTP próprio falha). Se confirmado: download só na variante `online`, ou via `adb push`/pendrive. **Não** reintroduzir `INTERNET` na offline sem decisão (RNF-01) | PENDENTE 🤖 investigar |

## Notas

- Itens 🧑 estão detalhados em `docs/testes-no-carro.md`.
- R8 mudou de natureza: antes havia serviço em foreground (Ferrostar);
  agora a navegação é uma tela do app. O risco de o sistema matar o
  processo com a tela apagada precisa de teste específico de
  recuperação (regra 10 do AGENTS.md).
