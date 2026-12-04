# Emulador de testes

> Espelho prático da matriz de dispositivos da seção 5.4 do plano.
> O emulador serve para desenvolvimento diário; **nada substitui a unidade
> TS18** para medições de performance e comportamento de ROM.

## Perfis (Android 10 / API 29, alinhados à unidade)

| AVD | Tela | Densidade | RAM | Uso |
|-----|------|-----------|-----|-----|
| `car-api29-tablet` | 1280×720 | 240 | 4 GB | Perfil principal (desenvolvimento diário) |
| `car-api29-small` | 1024×600 | 160 | 4 GB | Layout em tela menor |
| `car-api29-lowram` | 1280×720 | 240 | 2 GB | Teste de pressão de memória |

Todos são landscape-first; o app força `screenOrientation="landscape"`.

## Criar os AVDs

```sh
./tools/emulator-setup.sh
```

O script usa `sdkmanager`/`avdmanager` do Android SDK, baixa a system image
`system-images;android-29;google_apis;x86_64` se faltar e ajusta
`hw.lcd.*`/`hw.ramSize` no `config.ini` de cada AVD (em `~/.android/avd/`).

Subir um emulador:

```sh
"$ANDROID_HOME"/emulator/emulator -avd car-api29-tablet   # Git Bash
"%ANDROID_HOME%\emulator\emulator.exe" -avd car-api29-tablet  # cmd/PowerShell
```

## Instalar e executar o app

```sh
./gradlew :app:installOfflineDebug   # variante padrao (sem INTERNET)
adb devices                          # deve listar o emulador
```

Ou direto pelo APK: `adb install app/build/outputs/apk/offline/debug/app-offline-debug.apk`.

## Transformar o emulador em "unidade de teste"

```sh
# 1) Ver quem responde ao intent HOME hoje
adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME

# 2) Definir o Car Launcher como HOME
adb shell cmd package set-home-activity app.carlauncher.debug
# (se o comando nao existir nesta imagem, abra o app e aceite "Definir como
#  launcher padrao" no dialogo do sistema)

# 3) Voltar ao launcher do emulador (Launcher3)
adb shell cmd package set-home-activity com.google.android.apps.nexuslauncher
```

> Os comandos exatos podem variar por imagem; registre a saída real em
> `docs/recuperacao.md` — é o mesmo procedimento que depois será validado
> na unidade TS18.

## GPS simulado (Etapas 4/5/7)

No emulador: **⋮ (More) → Location** (ou `Ctrl+Shift+F11` → Location) e
injetar latitude/longitude ou um GPX. Rotas salvas ("Routes") permitem
reproduzir trajetos — útil para o `ReplayLocationSource`.

## Checklist rápido (espelha docs/testes-no-carro.md)

- [ ] Grade abre em ≤ 2 s; busca filtra sem acento
- [ ] Pressão longa → dock/ocultar/info; ocultos em ⚙ Configurações
- [ ] Status bar: hora, Wi-Fi, volume (BT normalmente ausente no emulador)
- [ ] Instalar/remover app → grade atualiza sem reiniciar
- [ ] `adb shell am kill app.carlauncher.debug` → reabrir → estado restaurado
- [ ] Forçar 3 crashes em < 60 s → modo de segurança com saída ao launcher
      original
- [ ] Sem I/O na main thread (StrictMode ativo em debug)

## Limitações conhecidas

- **Sem GPS real**: usar injeção de localização; a primeira "fix" do app de
  GPS não se aplica aqui.
- **Sem Bluetooth**: o ícone BT da barra de status não aparece (esperado).
- **Sem sensores veiculares** (acelerômetro/barômetro): medidores da Etapa 5
  devem ser testados na unidade.
- **Performance não representativa**: fps do mapa (Etapa 7) e abertura a frio
  só valem como ordem de grandeza.
