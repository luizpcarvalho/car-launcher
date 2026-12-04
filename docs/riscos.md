# Matriz de riscos

> Espelho da seção 8 do plano, com o status de validação de cada risco.
> Status: `PENDENTE` (ainda não validado) · `PASS`/`FAIL` (spike da Etapa 0).

| ID | Risco | Prob. | Impacto | Mitigação | Etapa | Status |
|----|-------|-------|---------|-----------|-------|--------|
| R1 | `valhalla-mobile` não carrega/roda na ABI ou versão do Android da unidade | Média | Alto | Spike S2; fallback A→D | 0 | PENDENTE (ABI desconhecida — ver device-profile) |
| R2 | MapLibre + PMTiles lento ou instável no chip | Baixa/Média | Alto | Spike S3; reduzir zoom máx. | 0, 7 | PENDENTE |
| R3 | Sem voz TTS pt-BR offline na ROM | Média→Alta (ROM genérica) | Médio | Spike S4; instalar motor/voz; plano B | 0, 10 | PENDENTE |
| R4 | ROM sem tela de acesso a notificações | Média | Médio | `adb shell cmd notification allow_listener …` | 0, 3 | PENDENTE |
| R5 | Localização simulada indisponível | Média | Baixo | `SimulatedRouteSource` + emulador | 0, 4 | PENDENTE |
| R6 | Tiles Valhalla incompatíveis com a versão embarcada | Média | Alto | Mesma versão no Docker; verify_pack | 6, 8 | PENDENTE |
| R7 | Memória insuficiente em rotas longas | Média | Médio | Medir; limitar alternativas | 8 | PENDENTE |
| R8 | ROM mata o serviço de navegação | Média→Alta (ROM genérica) | Alto | Serviço em 1º plano; whitelist/autostart | 10, 12 | PENDENTE |
| R9 | Sensores ausentes ou ruidosos | Alta (unidade genérica) | Baixo | Esconder medidores sem sensor | 0, 5 | PENDENTE |
| R10 | Launcher com bug deixa a unidade inutilizável | Baixa | Muito alto | Modo de segurança + recuperação | 0, 2, 12 | PARCIAL (procedimento em recuperacao.md) |
| R11 | Dados OSM esparsos (endereços, limites) | Alta | Médio | Buscar rua+cidade; esconder limite | 6, 9, 10 | PENDENTE |
| R12 | Mudança de API em libs (Ferrostar, MapLibre) | Média | Médio | Fixar versões; ADR; fallback | 10 | PENDENTE |
| R13 | R8/ProGuard quebra JNI | Média | Alto | Regras keep; testar APK release | 14 | PENDENTE |

## Novos riscos identificados na Etapa 1

| ID | Risco | Mitigação |
|----|-------|-----------|
| R14 | `targetSdk 36` exige `FOREGROUND_SERVICE_LOCATION` + tipo de serviço na Etapa 10 | Já previsto no plano; declarar permissões corretas quando o serviço for criado |
| R15 | ~~KSP com Kotlin~~ Resolvido: Kotlin fixado em 2.2.21 + KSP 2.2.21-2.0.5 por compatibilidade Hilt/AGP 8 (ver ADR 0002) | Fechado na Etapa 1 |
