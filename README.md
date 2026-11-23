# INSSAprova

App de estudos offline para o INSS, desenvolvido com Kotlin, Jetpack Compose e Room. Projeto independente, sem vínculo com o INSS ou com o Governo Federal.

## Compilar e testar

Com JDK 17 e Android SDK 35 instalados, execute:

```sh
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Use `./gradlew :app:connectedDebugAndroidTest` com um emulador ou celular conectado para executar o teste de navegação. O APK de depuração fica em `app/build/outputs/apk/debug/`.

## Banco de questões

O aplicativo importa `app/src/main/assets/questions.json` em lotes para o Room. A mesma versão do app reutiliza a importação registrada. A interface acompanha as questões e tentativas armazenadas no Room. A classificação da fonte e o subtema são derivados durante a importação, com preservação do crédito original.

Ao atualizar o arquivo, use um ID inédito para cada nova questão. Preserve o ID e a ordem das opções de questões existentes para manter o vínculo com as tentativas já registradas. Cada registro inclui ID, matéria, enunciado, opções, índice de gabarito começando em zero, explicação e fonte quando disponível. Incremente o `versionCode` sempre que distribuir um banco atualizado.

```sh
python3 tools/audit_questions.py --report /tmp/inssaprova-auditoria.json
```

A validação aponta erros estruturais e lista possíveis questões repetidas. Antes de alterar um item sinalizado, confira os operadores e as negações, a fonte, a data de referência, o gabarito e a compatibilidade da explicação com o enunciado. Questões legais exigem conferência na norma ou fonte oficial aplicável.

## Distribuição

O GitHub Actions verifica o banco, compila os APKs de depuração e release e executa os testes unitários. Para publicar um APK assinado, crie a tag correspondente à versão e execute o workflow **Android release** com os segredos `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` e `ANDROID_KEY_PASSWORD`. A chave de assinatura deve ser mantida entre atualizações da mesma instalação. O `versionCode` sempre aumenta, enquanto `versionName` segue MAJOR.MINOR.PATCH.

## Créditos

As fontes das questões aparecem no gabarito quando disponíveis. O contato do desenvolvedor está nas configurações do app.

### Tamanho do texto

Em **Configurações → Tamanho do texto**, escolha Padrão (100%), Grande (125%), Muito grande (150%) ou Máximo (200%). A mudança é imediata em todo o app e fica salva para a próxima abertura. A ampliação do Android continua sendo respeitada.
