# Governança de Desenvolvimento Multi-IA — INSSAprova Android

## 1. Diretrizes de Atuação
- **IA Principal:** Google AI Plus / Antigravity (Planejamento, refatoração arquitetural, análise de código e auditorias).
- **IA Complementar:** Codex gratuito (Auto-complete de código, trechos pontuais e geração de testes unitários).
- **Engenheiro / Humano Responsável:** Valdenor Tavares (Val).

## 2. Regras de Ouro
1. **Zero Vazamento de Credenciais:** Nunca incluir ou commitar `google-services.json`, `local.properties`, arquivos de chave (`.jks`/`.keystore`) ou arquivos `.env`.
2. **Desenvolvimento em Branches Separadas:** Nenhuma alteração direta na branch principal (`main`/`master`). Utilizar branches no padrão `feature/` ou `fix/`.
3. **Validação Antes do Merge:** Toda alteração exige compilação sem erros, passagem em testes e aprovação explícita antes de merge.
4. **Economia de Cota de IA:** Antigravity foca no contexto macro e arquivos complexos; Codex atua em autocompletar tarefas rotineiras de menor consumo.
