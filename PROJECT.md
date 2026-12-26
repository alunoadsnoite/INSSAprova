# Visão Geral do Projeto — INSSAprova Android

## 1. Resumo do Produto
Aplicativo Android focado no estudo preparatório para o concurso público de Técnico do Seguro Social do INSS (questões, simulados, acompanhamento de desempenho e legislação).

## 2. Arquitetura e Stack Tecnológica
- **Plataforma:** Android Native (Kotlin/Java).
- **Ambiente de Desenvolvimento:** Fedora Workstation / VS Code / Android Studio.
- **Backend & Serviços:** Firebase (Authentication, Firestore/Realtime Database, Analytics).
- **Vetor de Distribuição:** GitHub (`alunoadsnoite`), F-Droid, lojas alternativas.
- **Gerenciador de Build:** Gradle.

## 3. Segurança e Configuração Local
- As credenciais de produção e chaves do Firebase são mantidas estritamente no ambiente local e injetadas no build via `local.properties` e `google-services.json` (ambos no `.gitignore`).
