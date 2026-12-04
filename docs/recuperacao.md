# Procedimento de recuperação — voltar ao launcher original

> Objetivo (RNF-02/R10): a unidade **nunca** pode ficar sem tela inicial.
> Este documento deve ser preenchido e **validado na unidade** antes de o app
> ser definido como HOME (Etapa 2, tarefa 2.1/0.5).

## Estado atual (Etapa 1)

O app ainda **não** é launcher padrão: abre como app normal pela gaveta.
Não há risco de a unidade ficar sem Home.

## Quando o app virar HOME (Etapa 2)

Documentar aqui, com comandos reais testados na unidade:

1. **Via ajustes da unidade** (caminho principal):
   - Ajustes → Apps → Car Launcher → definir como padrão / limpar padrão.
   - _Preencher após 🧑 validar na unidade._

2. **Via ADB** (se o caminho 1 não existir na ROM):
   ```sh
   adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
   # anotar o componente do launcher original, ex.:
   # app.carlauncher/.MainActivity  <- nosso
   # <pacote.original>/.<Activity>  <- original da unidade
   adb shell cmd package set-home-activity <componente.original>
   # alternativa genérica:
   adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n <componente.original>
   ```

3. **Modo de segurança do app** (Etapa 2, tarefa 2.8):
   - 3 crashes em 60 s → próximo start abre tela mínima com botão
     "Abrir launcher original" (usa o `Intent` de HOME acima).

## Regras

- **Nunca** desabilitar nem desinstalar o launcher original da unidade.
- Todo passo 🧑 deve ser executado na unidade real e ter a saída registrada aqui.
