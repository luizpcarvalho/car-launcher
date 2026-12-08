# Embed de app de mapa de terceiros na home (Here WeGo etc.)

> Pesquisa de 2026-12-07, branch `feat/organic-maps`. Status: **em
> investigação — nada implementado**. Retomar quando a TS18 estiver
> acessível via ADB.

## Objetivo

Renderizar o app de mapa já instalado na head unit (Here WeGo, visto na
foto do usuário) **dentro da área do card de mapa** do dashboard, no
lugar do mini-mapa Organic Maps — como o launcher stock faz nos temas.

## O que já foi descartado

- **API pública Android 10:** não existe como embutir a Activity de
  outro app num View. Activity embedding (Jetpack WindowManager) exige
  `splitAttributes` declarados pela Activity hospedada e é same-app.
- **VirtualDisplay/Presentation:** só renderiza conteúdo próprio.
- **AppWidgetHost:** único caminho oficial de conteúdo de terceiros num
  layout próprio, mas Here WeGo/Google Maps/Waze **não expõem widget de
  mapa vivo** (widgets do WeGo são só Android Auto/CarPlay).
- **Screenshot/overlay estático:** sem interatividade.

## O mecanismo que o stock usa (confirmado)

Launcher stock Topway/FYT embute o app de navegação via **API oculta de
sistema**:

- `android.app.ActivityView` (API 29 — ViewGroup que implementa
  `TaskEmbedder.Host`, hospeda Activities de outros apps). Deprecado no
  Android 12 → `TaskView` no SystemUI.
- Requer app **privileged/system**: `sharedUserId="android.uid.system"`
  + `/system/priv-app` ou assinatura com a **chave da plataforma**.
- A Activity alvo precisa de `android:resizeableActivity="true"` e
  `android:allowEmbedded="true"` no manifest — **ponto crítico**: apps
  de terceiros raramente declaram `allowEmbedded`.
- Firmware FYT usa a **testkey pública do AOSP** → APK assinado com ela
  + `sharedUserId` funciona sem root (provado pelo projeto
  `vasyl91/FYT-Launcher-Mod`). Desconhecido para Topway.
- Alternativa sem assinatura: root + LSPosed
  (`vasyl91/Full-Interface-PiP` impede UI mínima no PiP).

## Cenários possíveis (depende do que a TS18 mostrar)

| Resultado da verificação | Caminho |
|---|---|
| Here WeGo declara `allowEmbedded` + firmware testkey | Variante "system" do launcher: assinar com testkey AOSP + `sharedUserId="android.uid.system"`, usar ActivityView/TaskEmbedder para hospedar a Activity do Here no lugar do `OrganicMapsSurface` do mini-mapa |
| `allowEmbedded` ausente | Embed inviável mesmo com root → usar PiP do sistema (já funciona) ou WebView com mapa web (HERE Maps JS SDK / MapLibre GL + PMTiles — os arquivos scratch PMTiles/MBTiles da raiz eram para isso) |
| App de mapa for o OEM (não Here/Play Store) | Pode ter integração proprietária com os temas — inspecionar intents/serviços/widget |

## Comandos para rodar na TS18 (ADB)

```sh
# 1. Apps de mapa instalados
adb shell pm list packages | grep -iE "here|maps|waze|navi|igo|tomtom|sygic|fyt|topway|car"

# 2. Manifest do Here WeGo: allowEmbedded? resizeableActivity?
adb shell pm path com.here.app.maps
adb pull <caminho_do_apk> here.apk
aapt2 dump xmltree here.apk AndroidManifest.xml | grep -iE "allowEmbedded|resizeableActivity|taskAffinity|excludeFromRecents"

# 3. Chave da plataforma (testkey AOSP?)
adb pull /system/framework/framework-res.apk /tmp/fw.apk
apksigner verify --print-certs /tmp/fw.apk | grep -i "CN="
# testkey AOSP: OU=Android, O=Android, L=Mountain View, ST=California, C=US

# 4. App de navegação padrão do sistema / PiP
adb shell settings get secure navigation_mode
adb shell dumpsys window | grep -i "pip\|freeform" | head
```

## Notas

- O **PiP do firmware já funciona** sobre qualquer launcher (confirmado
  pelo usuário) — cobre o caso "mapa flutuante" sem código.
- Card "Navegação" (ícones de apps geo:) foi implementado e
  **revertido** a pedido — era só deep-link, não embed.
- HERE SDK for Android seria o único embed "de verdade" sem root, mas é
  app próprio (não o Here WeGo instalado) e exige licença/API key.
