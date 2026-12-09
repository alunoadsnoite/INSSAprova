# INSSAprova — aplicativo Android de estudos offline para o concurso do INSS

[![Baixar APK 3.2.0-beta.2](https://img.shields.io/badge/Baixar_APK-3.2.0--beta.2-008577?style=for-the-badge&logo=android)](https://github.com/alunoadsnoite/INSSAprova/releases/download/v3.2.0-beta.2/INSSAprova-3.2.0-beta.2-release.apk)

**APK de referência: 3.0.0 — INSSAprova-3.0.0.apk**

O botão acima abre o APK 3.0.0 enviado pelo desenvolvedor, na sua conta do ChatGPT. É necessário entrar na conta que possui o arquivo. O APK ainda não foi anexado a uma Release do GitHub. Esta indicação identifica o arquivo disponibilizado; não confirma que o código-fonte desta branch corresponde a esse APK.

[Releases no GitHub](https://github.com/alunoadsnoite/INSSAprova/releases). A publicação anterior, 2.6.0-alpha.3, está disponível [nesta release](https://github.com/alunoadsnoite/INSSAprova/releases/tag/v2.6.0-alpha.3). Como o repositório é privado, entre na sua conta do GitHub para acessar as releases.

App de estudos offline para o INSS, desenvolvido com Kotlin, Jetpack Compose e Room. Projeto independente, sem vínculo com o INSS ou com o Governo Federal.

## O que o aplicativo oferece

- Estudo offline com banco de questões armazenado no dispositivo.
- Questões com alternativas, gabarito e explicação da resposta.
- Registro local de tentativas usando Room.
- Interface Android desenvolvida com Kotlin e Jetpack Compose.

## Código-fonte e distribuição

Este repositório reúne o código-fonte e as instruções de compilação do INSSAprova. Consulte a [área de releases](https://github.com/alunoadsnoite/INSSAprova/releases) para verificar versões publicadas e os arquivos disponíveis em cada uma.

Desenvolvido por **Valdenor Tavares (alunoadsnoite)**. Conheça também o [RevisaCiclo](https://github.com/alunoadsnoite/RevisaCiclo), para organizar estudos e revisões, e os [demais projetos Android](https://github.com/alunoadsnoite).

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

