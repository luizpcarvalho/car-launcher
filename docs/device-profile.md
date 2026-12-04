# Perfil do dispositivo — TS18 (Unisoc UIS8581A)

> **Status:** ASSUMIDO — sonda real pendente (🧑 Etapa 0). Valores abaixo são a
> hipótese de trabalho definida pelo dono em 2026-12-04 e devem ser confirmados
> rodando `tools/device-probe.sh` com a unidade conectada via ADB.

## Identificação

| Item | Valor assumido | Como confirmar |
|------|----------------|----------------|
| Produto | Multimídia Android TS18 (chip Unisoc UIS8581A) | Etiqueta/caixa |
| SoC | Unisoc UIS8581A, 8 núcleos | `getprop ro.hardware`, `cat /proc/cpuinfo` |
| RAM | 4 GB | `head -3 /proc/meminfo` |
| Armazenamento | 64 GB | `df -h /sdcard` |
| Android | **10 (API 29)** | `getprop ro.build.version.release` / `.sdk` |
| ABI | **Desconhecida** — assumir `arm64-v8a` + `armeabi-v7a` | `getprop ro.product.cpu.abilist` |
| Tela | 9" ; resolução provável 1024×600 ou 1280×720 | `wm size`, `wm density` |

## Consequências para o build

- `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36` (ver ADR 0002).
- Compilar para ambas as ABIs até confirmação; remover a não usada depois.
- Sensores (bússola, inclinômetro, força G, altitude): **desconhecidos** —
  medidores só aparecem se o hardware tiver (RF-06); confirmar com
  `dumpsys sensorservice`.
- Voz TTS pt-BR: ROM chinesa genérica — risco R3 alto; confirmar na Etapa 0
  spike S4.
- Launcher original da unidade: desconhecido — obrigatório documentar em
  `docs/recuperacao.md` antes de definir o app como HOME (Etapa 2).

## Pendências 🧑 (Etapa 0)

1. Ativar depuração ADB e conectar (`adb devices`).
2. Rodar `tools/device-probe.sh` e colar a saída neste arquivo.
3. Teste de GPS com app de diagnóstico (primeira fix, taxa, módulo externo).
4. Confirmar ABI, launcher original, TTS pt-BR, sensores, GPS, mídia.
