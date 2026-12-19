# Histórico de versões

## 3.3.0-beta.8

- Alinhamento com o INSS Aprova Web: "trilha de estudo" renomeada para **Circuito de Estudo** na interface e nos títulos de sessão novos (prefixo antigo continua reconhecido em sessões salvas); "Voltar à trilha" vira "Voltar ao Circuito de Estudo".
- Tela de acesso atualizada: **30.000 questões comentadas, estilo Cebraspe** (antes 21.071), simulado "estilo Cebraspe", Circuitos de Estudo e blog gratuito de **26 temas em 7 matérias** citados; preço exibido fixo em **R$ 24,90** (removida a regra por data que ainda previa R$ 20 até 14/12/2026).
- **Aprovinho** (mascote do site) em pontos de pausa, imagens estáticas otimizadas (360×360), já no desenho novo de **Técnico do Seguro Social** (camisa branca, crachá e pasta "DEFERIDO", o mesmo do site): acenando nas boas-vindas e no login, apontando na meta do dia (troféu quando concluída), chave-fenda no cabeçalho do Circuito de Estudo, descansando no acesso inativo, troféu na tela de preço e na meta conquistada, pensando na frase/versículo do dia. Nunca durante questão/flashcard, sem animação (respeita remover-animações/modo foco por construção).
- E-mail de suporte padronizado para **valdenorsa@proton.me** (o mesmo dos reportes do site).
- **98 mapas mentais corrigidos** após auditoria completa dos 266 (erro grave de conteúdo: gabaritos invertidos, lei revogada como vigente, prazos/valores errados), refeitos no layout da série nova com logomarca. O cache de mapas ganhou invalidação seletiva: mapa corrigido já baixado é rebaixado uma vez na primeira abertura; os demais não são rebaixados.

## 3.3.0-beta.7

- Sincronização de progresso com o site via `users/{uid}/progress/state` (merge sem apagar tentativas) e correções para não quebrar sem Firebase inicializado.

## 3.3.0-beta.6

- Configurações: cabeçalhos das seções alinhados com a mesma altura mínima, título à esquerda e sinal de expandir/recolher sempre na mesma posição; espaçamento uniforme entre os cartões.
- Acessibilidade: cada seção é anunciada como botão com estado expandido/recolhido e alvo de toque de pelo menos 56 dp, inclusive com fonte ampliada.

## 3.3.0-beta.5

- Correção de crash `IllegalArgumentException: current must not be NaN`: todas as frações de barras de progresso (meta, XP, domínio, simulado, sincronização) passam por cálculo seguro que trata denominador zero/NaN/Infinito como 0.

## 3.3.0-beta.4

- Tela de acesso mostra benefícios (21.071 questões comentadas, offline após sincronizar, simulado Cebraspe, revisão espaçada), preço por data (R$ 20 até 14/12/2026, R$ 24,90 a partir de 15/12/2026), passos do Pix e linguagem simples.
- Na prática, tocar numa alternativa só marca; a resposta vale ao tocar em "Confirmar resposta" (simulado inalterado).
- "Revisar hoje" vira card principal na tela inicial quando há revisões vencidas.
- Cartão de boas-vindas "Comece por aqui" no primeiro uso, dispensável.

## 3.3.0-beta.3

- Confiança marcada no simulado passa a ser gravada nas tentativas (antes era descartada na entrega/expiração), alimentando SM-2, diagnóstico e caderno de erros.
- Acerto com dúvida volta em no máximo 3 dias na revisão espaçada, mesmo com intervalo SM-2 maior.
- Causa do erro pode ser registrada na hora da correção, além do caderno de erros.
- Flashcards de erros incluem acertos por chute/dúvida (conhecimento instável).
- Fila "Revisar hoje" prioriza erros com certeza, depois erros, depois acertos instáveis.
- XP: questão inédita acertada de primeira vale 10, recuperada depois vale 5, ainda não acertada vale 2 (antes 5 por responder, mesmo errando).
- Desempenho por assunto usa o tópico efetivo classificado, igual ao diagnóstico.

## 3.3.0-beta.2

- Nova identidade visual nas cores tradicionais do INSS / Previdência Social: azul #0072BC predominante, verde #009739 para acertos e indicadores positivos, amarelo #F9B233 para destaques (texto preto sobre amarelo), branco nos fundos e preto no texto; vermelho mantido para erros.

## 3.3.0-beta.1

- Aviso de nova versão do APK na tela inicial (GitHub Releases, verificação no máximo 1x/dia, com link de download e opção de adiar).
- Registro local de crash com opção de compartilhar em Configurações → Sobre (sem envio automático).
- Matéria desconhecida não vira mais Previdenciário silenciosamente: entra em quarentena, contável em Configurações → Sobre e fora de matérias/simulados.
- Classificador heurístico de tópico e dificuldade para questões importadas com tópico genérico ou dificuldade "Não classificada", lido por diagnóstico, plano adaptativo, recomendação de treino e filtros.
- Simulado personalizado na tela inicial (disciplina, dificuldade, quantidade, tempo e penalidade), reusando o motor de sessão.
- Causa do erro no caderno de erros (desatenção, interpretação, conteúdo, lei desatualizada), persistida e resumida.
- Flashcards dos erros com contagem e resposta rotulada; passe de acessibilidade (descrições para leitor de tela) nas telas principais.

## 3.2.0-beta.2

- Mapas mentais sob demanda via Firestore, fora do APK (APK de ~100 MB para ~3,8 MB), com cache e validação de hash.
- Banco de questões sincronizado pacote a pacote pelo manifesto.


## 3.0.6 - 2026-12-01

- Correção da responsividade dos mapas mentais.
- Controles compactos de zoom e restauração.
- Visualização em tela cheia.
- Otimização do consumo de memória das imagens.
- Tratamento de falhas no carregamento dos mapas.
- Integração de 300 novas questões autorais.
- Banco integrado com 11.614 questões.
- Plano adaptativo de 210 dias.
- Preservação do histórico e progresso.

## 2.6.0-alpha.3

- Adiciona 300 questões autorais comentadas: 180 Previdenciário, 45 Português e 15 de cada uma das outras cinco disciplinas; 100 por dificuldade.
- Plano opcional de 210 dias com metas progressivas de 30/50/60, data estimada editável e manutenção da meta manual.
- Inclui revisões dentro da proporção aproximada de 60% de Previdenciário; alinha contagem diária de questões distintas.
- Expõe dificuldade Difícil no treino e no caderno de erros.
- Publica APK com certificado original e download direto no README.
- Mantém o banco original e os IDs anteriores; a carga do suplemento ocorre na mesma transação de atualização, sem apagar histórico.

## 3.0.5

- As configurações de incentivo permitem marcar separadamente versículos, mensagens motivacionais e reflexões reformadas. Sem seleção, os incentivos ficam desativados.
- A atualização e a restauração de backups preservam as preferências de incentivo existentes.

## 3.0.4

- 9 questões comentadas de Direito Previdenciário, adaptadas das provas de Analista e Técnico Previdenciário da Niterói Prev (Instituto Consulplan, 2025) com gabarito pós-recurso.
- O banco passa a 11.314 questões. Em **Buscar questões**, pesquise `Consulplan 2025`.

## 3.0.3

- 62 questões de múltipla escolha adaptadas de provas de 2024 a 2026. FCC e FGV ampliam a cobertura das sete matérias. Cesgranrio, Vunesp e Instituto AOCP complementam Previdenciário.
- O banco passa a 11.305 questões. Em **Buscar questões**, combine banca e ano, por exemplo `FCC Provas 2024` ou `FGV Provas 2025`.

## 3.0.2

- 59 adaptações comentadas de provas do Cebraspe de 2024 a 2026 nas sete matérias. Cada adaptação identifica a prova de origem e usa o gabarito definitivo. O banco passa a 11.243 questões.
- Em **Buscar questões**, pesquise `Cebraspe Provas 2024`, `Cebraspe Provas 2025` ou `Cebraspe Provas 2026`. Acrescente a matéria para refinar a busca.

## 3.0.1

- Três questões inéditas de Previdenciário importadas dos módulos B e C de Eduardo Tanaka, com gabarito comentado. Banco com 11.184 questões.

## 3.0.0

- O backup offline inclui a última sessão, respostas, marcações, favoritos, anotações e preferências de incentivo.
- A restauração aceita arquivos antigos e valida as referências às questões antes de substituir o histórico.
- O banco contém 11.181 questões. A versão mantém os identificadores das questões e os vínculos com o histórico.

## 2.9.0

- O resultado do simulado completo inclui tempo utilizado, nota líquida e desempenho por assunto e bloco.
- O botão Refazer erros inicia um treino sem limite de tempo com todos os itens errados do simulado concluído.
- A atualização preserva itens, respostas, marcações e histórico de estudo. O tempo é registrado em simulados finalizados a partir desta versão.

## 2.8.0

- O plano diário prioriza erros cometidos com alta confiança, revisões vencidas e assuntos recorrentes nas provas de Técnico do Seguro Social.
- O progresso diário conta questões distintas. A fila evita repetir questões respondidas no mesmo dia e alterna as matérias de conhecimentos básicos.
- 30 questões autorais de compreensão e interpretação de textos, dez por dificuldade. O banco passa a 11.181 questões.

## 2.7.0

- Banco com 11.151 questões ativas e 128 novos itens autorais com gabarito comentado.
- Atualizações previdenciárias organizadas em 14 subgrupos para prática. Os subgrupos reutilizam as questões dos assuntos existentes.
- Praticar questões oferece o filtro Difícil quando há itens nesse nível e reconhece as marcações históricas “Básica” e “Média”.
- Configurações de incentivo incluem reflexões reformadas com atribuição e acesso à fonte.

## 2.6.0

- Resumos teóricos com leitura offline e registro de confiança ao responder questões.
- Diagnóstico por assunto e recomendações de treino que consideram erros cometidos com confiança e acertos por chute.
- Banco com 11.023 questões ativas, incluindo 303 novos itens de Previdenciário com gabarito comentado.
- 464 repetições confirmadas retiradas dos treinos. Seus identificadores continuam disponíveis para histórico e sessões salvas.
- Oito subtemas de Direito Previdenciário unificados nos filtros e indicadores. A atualização preserva IDs e o progresso de estudo.

## 2.5.0-beta.1

- Integra a Home compacta, a Central de Estudos e as mensagens de incentivo da 2.5 ao banco e aos materiais offline da 2.4.2.
- Usa a progressão de 750 XP por nível na Home e no painel de evolução.
- Mapas mentais e flashcards estão disponíveis na Home e na Central de Estudos.

## 2.4.2

- 152 questões autorais ampliam o banco para 11.184 itens e garantem pelo menos 10 enunciados distintos, pela normalização editorial, em cada assunto do catálogo.
- Reforço em seguro-defeso, aposentadoria da pessoa com deficiência e CNIS.
- Os itens de reforma foram redistribuídos pelo conteúdo cobrado. Questões de crimes e contribuições foram encaminhadas aos assuntos próprios.
- A biblioteca de revisão tem 120 flashcards, com 31 de Previdenciário, e os atalhos receberam novos ícones.
- As 11 páginas dos dois cadernos complementares de mapas mentais aparecem junto dos respectivos assuntos em Previdenciário.

## 2.4.1

- Banco com 11.032 questões. Foram incorporadas 32 questões do lote de revisão, com gabarito comentado e assunto. Quatro questões existentes foram identificadas na conferência de duplicatas.

## 2.4.0

- As 11.000 questões têm assunto de estudo nas sete matérias. Os IDs e gabaritos do banco foram preservados.
- A biblioteca offline cobre todas as normas solicitadas e inclui a Lei nº 15.156/2025, relacionada à síndrome congênita do Zika. Cada obra indica a edição disponível e oferece acesso à fonte oficial.
- Os artigos aceitam múltiplos destaques por trecho, com quatro cores e remoção individual.
- Mapas mentais e flashcards estão disponíveis pelos atalhos da tela inicial.
- Cada nível requer 750 XP. Dedicado passa ao nível 10, Mestre dos estudos ao nível 40, e as novas patentes Mentor e Lenda começam nos níveis 55 e 75.

## 0.3.0

- Banco de 11.000 questões, com 650 novas fáceis em 65 subtemas e 350 de nível médio em sete subtemas de Previdenciário.
- Filtros de dificuldade e acesso às atualizações previdenciárias.
- Simulado de 120 itens no formato histórico do INSS, mapa de itens e resultado por bloco.
- Próximo treino recomendado por subtema e indicadores de primeira tentativa e revisão.
- Fonte e canal de reporte no gabarito, com conferência inicial de itens previdenciários.

## 0.2.9

- Catálogo, agendamento e estatísticas calculados em segundo plano.
- Tema migrado para DataStore e schema do Room versionado.
- Seleção de questões no Caderno de erros, busca também nas explicações e aviso de término do simulado.

## 0.2.8

- Importação do banco em lotes e armazenamento de opções, tipo de fonte e subtema no Room.
- Busca offline, ajuda de estudo e lista das questões mais erradas.
- Repetição espaçada SM-2 adaptada às respostas certas e erradas.
- Transferência do banco de estudo e preferências entre dispositivos pelo Android.
- Gradle Wrapper, catálogo de versões, KSP, auditoria do banco e validações automatizadas.

## 0.2.7

- Navegação na prática, progresso e explicações recolhíveis.
- Resultados por subtema, filtro de erros recentes e revisão espaçada.

## 0.2.6

- Questões aleatórias individuais com sorteio seguinte na mesma tela.
