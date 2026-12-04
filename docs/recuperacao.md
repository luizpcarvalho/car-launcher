# Procedimento de recuperação — voltar ao launcher original

> Objetivo (RNF-02/R10): a unidade **nunca** pode ficar sem tela inicial.
> Este documento deve ser preenchido e **validado na unidade** antes de o app
> ser definido como HOME (Etapa 2, tarefa 2.1/0.5).

## Estado atual (Etapa 2)

O app declara o intent-filter HOME e pode ser escolhido como launcher padrão,
mas ainda **não** foi definido como padrão na unidade (pendente 🧑). Até lá,
abre como app normal pela gaveta — sem risco de a unidade ficar sem Home.

## Quando o app virar HOME (Etapa 2)

O `MainActivity` já declara o intent-filter HOME (MAIN + HOME + DEFAULT) e um
segundo filtro LAUNCHER. Pendente apenas 🧑 definir como padrão na unidade.

1. **Via ajustes da unidade** (caminho principal):
   - Ajustes → Apps → Car Launcher → definir como padrão / limpar padrão.
   - _Preencher após 🧑 validar na unidade._

2. **Via ADB** (se o caminho 1 não existir na ROM):
   ```sh
   # descobrir o componente do launcher original:
   adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
   # anotar o componente do launcher original, ex.:
   # app.carlauncher/.MainActivity  <- nosso
   # <pacote.original>/.<Activity>  <- original da unidade
   adb shell cmd package set-home-activity <componente.original>
   # alternativa genérica:
   adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n <componente.original>
   ```

3. **Modo de segurança do app** (implementado na Etapa 2, tarefa 2.8):
   - `CrashGuard` grava timestamps de crashes não tratados; ao atingir
     **3 crashes em 60 s**, a próxima abertura mostra a `SafetyScreen` com
     dois botões:
     - **"Abrir launcher original"**: resolve o intent HOME via
       `queryIntentActivities` excluindo o próprio pacote e abre o primeiro
       candidato (o launcher original da unidade).
     - **"Tentar novamente"**: zera o contador e reabre o app.
   - Módulos opcionais (mídia, clima etc.) deverão consultar
     `CrashGuard.shouldEnterSafeMode()` antes de inicializar recursos pesados.

## Regras

- **Nunca** desabilitar nem desinstalar o launcher original da unidade.
- Todo passo 🧑 deve ser executado na unidade real e ter a saída registrada aqui.
