# INSSAprova

**Aplicativo Android de estudos para o concurso do INSS (Técnico do Seguro Social), estilo Cebraspe — companheiro do [INSS Aprova Web](https://inssaprovaweb.web.app), com o mesmo banco, a mesma conta e o mascote Aprovinho.**

[![Baixar APK](https://img.shields.io/badge/Baixar_APK-3.3.0--beta.7-0072BC?style=for-the-badge&logo=android)](https://github.com/alunoadsnoite/INSSAprova/releases/download/v3.3.0-beta.7/INSSAprova-3.3.0-beta.7-release.apk)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/alunoadsnoite/INSSAprova/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)

> Projeto independente, sem vínculo com o INSS ou com o Governo Federal.

## Download e instalação

A distribuição é **fora da Play Store**, direto pelas releases deste repositório:

1. Baixe o APK da [versão mais recente](https://github.com/alunoadsnoite/INSSAprova/releases/tag/v3.3.0-beta.7).
2. Abra o arquivo no celular e permita a instalação quando o Android perguntar.
3. Para atualizar, instale o APK novo **por cima** da versão anterior, sem desinstalar — seu progresso é mantido.
4. A partir da 3.3.0, o próprio app avisa na tela inicial quando há versão nova.

Requer **Android 8.0 ou superior**. O primeiro uso precisa de internet e login para sincronizar o banco de questões; depois disso, o estudo funciona **offline**.

## O que o app oferece

- **Banco com 30.000 questões comentadas estilo Cebraspe**, sincronizado pacote a pacote com validação de integridade (manifesto + hash) e atualizado sem precisar reinstalar o app.
- **Simulado completo estilo Cebraspe**: 120 itens (50 de conhecimentos básicos + 70 específicos), 3h30, pontuação +1/−1, item em branco permitido, mapa de itens e nota líquida por bloco e por assunto.
- **Simulado personalizado**: escolha disciplina, dificuldade, quantidade, tempo e penalidade.
- **Circuitos de Estudo** guiados por assunto (revisão vencida, erro e questão inédita), **questão do dia**, **frase/versículo do dia** e **meta diária** de questões distintas — com o Aprovinho nos pontos de pausa, nunca durante uma questão.
- **Teoria gratuita no site**: blog com **26 temas em 7 matérias**, sem login. No site também dá para praticar **5 questões grátis por dia** sem pagar; o acesso completo (site + app, mesma conta Google) é **R$ 24,90, pagamento único/vitalício** (dez/2026).
- **Confiança por resposta** (chute, dúvida ou certeza) alimentando o diagnóstico: o app distingue erro conceitual de lacuna de conteúdo.
- **Revisão espaçada (SM-2)** derivada do seu histórico e **plano diário adaptativo** que prioriza erros com confiança, revisões vencidas e assuntos de maior incidência histórica.
- **Caderno de erros** com filtros e **causa do erro** (desatenção, interpretação, conteúdo ou lei desatualizada).
- **Flashcards gerados dos seus erros**, além dos cartões fixos de revisão.
- **Diagnóstico por assunto** baseado na primeira tentativa, sem inflar o acerto com repetições.
- **266 mapas mentais** baixados sob demanda e guardados em cache no aparelho — o APK continua leve (menos de 4 MB).
- **Legislação offline** com destaques em cores, notas e favoritos.
- Classificação automática de tópico e dificuldade das questões importadas, para o diagnóstico continuar preciso conforme o banco cresce.

## Disciplinas

Português · Direito Previdenciário · Direito Constitucional · Direito Administrativo · Ética no Serviço Público · Informática · Raciocínio Lógico

## Novidades da 3.3.0-beta.8

- Alinhamento com o site: "trilha" vira **Circuito de Estudo** (sessões antigas continuam reconhecidas), banco anunciado como **30.000 questões comentadas estilo Cebraspe**, blog de **26 temas/7 matérias** citado na tela de acesso e preço fixo **R$ 24,90**.
- **Aprovinho** nos pontos de pausa, como no site: acenando nas boas-vindas/acesso, apontando na meta do dia, chave-fenda no Circuito de Estudo, descansando no acesso inativo, troféu na meta conquistada/preço e pensando na frase do dia. Imagens estáticas: sem animação, nunca durante questão/flashcard.
- **98 mapas mentais corrigidos** (auditoria dos 266): gabaritos invertidos, lei revogada e prazos errados refeitos no layout novo com logomarca; quem já tinha baixado um mapa corrigido recebe a versão nova automaticamente ao abrir.

## Novidades da 3.3.0-beta.7

- Sincronização de progresso com o site (`users/{uid}/progress/state`): tentativas, favoritos, revisar-depois, meta e datas mesclados nos dois sentidos, sem apagar nada.

## Novidades da 3.3.0-beta.6

- Seções de Configurações alinhadas, com espaçamento uniforme e estado expandido/recolhido anunciado para acessibilidade.

## Novidades da 3.3.0-beta.5

- Correção de crash em barras de progresso quando a fração era NaN (meta/sessão vazia).

## Novidades da 3.3.0-beta.4

- UX: tela de acesso com benefícios, preço por data e passos do Pix; prática com "Confirmar resposta" contra toque acidental; "Revisar hoje" como card principal; cartão "Comece por aqui" no primeiro uso.

## Novidades da 3.3.0-beta.3

- Estudo reverso reforçado: confiança do simulado agora é gravada e alimenta revisão/diagnóstico; acerto com dúvida volta em até 3 dias; causa do erro registrável na hora da correção; flashcards incluem acertos por chute/dúvida; fila de revisão prioriza falsa certeza e erros; XP premia acerto de primeira e recuperação, não volume de cliques.

## Novidades da 3.3.0-beta.2

- Nova identidade visual nas cores do INSS: azul predominante, verde nos acertos e amarelo nos destaques.

## Novidades da 3.3.0-beta.1

- Aviso de nova versão do APK dentro do app, com botão de download.
- Simulado personalizado na tela inicial.
- Causa do erro no caderno de erros e flashcards dos erros melhorados.
- Classificador de tópico/dificuldade para questões importadas.
- Matérias desconhecidas em quarentena, nunca classificadas silenciosamente como Previdenciário.
- Registro local de falhas, compartilhável pelo usuário em Configurações → Sobre.
- Melhorias de acessibilidade para leitor de tela.

Histórico completo no [CHANGELOG](CHANGELOG.md).

## Privacidade

O progresso de estudo fica no aparelho (Room) e sincroniza com a conta do usuário. Registros de falha ficam só no aparelho e só saem dele se o usuário compartilhar manualmente. Nenhum dado é vendido ou usado para publicidade.

## Tecnologia

Kotlin · Jetpack Compose (Material 3) · Room · WorkManager · Firebase Auth e Firestore para sincronização do banco e do progresso.

## Compilar e testar

Com JDK 17 e Android SDK 35 instalados:

```sh
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Use `./gradlew :app:connectedDebugAndroidTest` com um emulador ou celular conectado para o teste de navegação. O APK de depuração fica em `app/build/outputs/apk/debug/`.

## Banco de questões

O banco vivo fica no Firestore (`questionPacks` + `config/questionBankManifest`) e é sincronizado pacote a pacote com validação de hash; o `questions.json` do repositório é referência/auditoria e não vai no APK.

Ao atualizar questões, use um ID inédito para cada nova questão e preserve ID e ordem das opções das existentes, para manter o vínculo com as tentativas já registradas. Cada registro inclui ID, matéria, enunciado, opções, índice de gabarito começando em zero, explicação e fonte quando disponível.

```sh
python3 tools/audit_questions.py --report /tmp/inssaprova-auditoria.json
```

A validação aponta erros estruturais e possíveis questões repetidas. Antes de alterar um item sinalizado, confira operadores e negações, fonte, data de referência, gabarito e a explicação. Questões legais exigem conferência na norma ou fonte oficial aplicável.

## Publicar uma nova versão

O GitHub Actions verifica o banco, roda lint e testes e compila os APKs. Para publicar um APK assinado, crie a tag correspondente à versão (`v<versionName>`) e execute o workflow **Android release** a partir da branch da versão, com os segredos de assinatura configurados no repositório. O `versionCode` sempre aumenta; `versionName` segue MAJOR.MINOR.PATCH.

## Autor

Desenvolvido por **Valdenor Tavares ([alunoadsnoite](https://github.com/alunoadsnoite))**. Conheça também o [RevisaCiclo](https://github.com/alunoadsnoite/RevisaCiclo), para organizar estudos e revisões, e os [demais projetos Android](https://github.com/alunoadsnoite).

As fontes das questões aparecem no gabarito quando disponíveis. O contato do desenvolvedor está nas configurações do app.
