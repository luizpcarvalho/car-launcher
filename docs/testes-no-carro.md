# Checklist de testes no carro

> Espelho da seção 9 do plano. Cada sessão registra: data, versão do app,
> versão do pacote de mapas e resultado. **Nada é declarado validado sem
> passar por aqui com a unidade real.**

## Sessão: ____________  Data: ____/____/______  App: v____  Mapas: ____

### Launcher
- [ ] Abre como app normal (Etapa 1 — ainda não é HOME)
- [ ] Tela "Olá" renderiza sem crash em landscape
- [ ] APK `offline` instalado e abre (🧑)

### Pendências gerais da Etapa 1 🧑
- [ ] Instalar `app-debug.apk` da variante **offline** na unidade/emulador
- [ ] Confirmar que o app abre e a tela aparece
- [ ] (Quando houver device profile real) re-rodar `tools/device-probe.sh`

### Mídia / GPS / Mapa / Navegação
- _(preencher nas etapas correspondentes)_

### Estabilidade
- [ ] Sem crash no arranque (logcat limpo: `adb logcat | grep -i carlauncher`)
