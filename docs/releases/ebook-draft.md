# Leituras — notas de desenvolvimento (draft)

Funcionalidades experimentais, não incluídas na release 0.1.5. Definir a versão de lançamento e validar o fluxo completo antes de integrar.

- **Leituras:** estante privada com importação SAF (`.epub`, `.md`, `.txt`), temas (*Rosa à meia-noite*, *Creme suave*, *Sépia*), painel `Aa`, destaque por parágrafo, pré-geração offline do livro inteiro, notificações de progresso com tempo estimado (ETA) e geração contínua em segundo plano (`AudiobookMediaService` e `TtsBackgroundTaskService`).
- **EdgeTTS (GGML/GGUF):** motor neural on-device compartilhado (`libedgetts.so`) com Kokoro-82M e Orpheus-3B (incluindo clonagem de voz zero-shot embutida e `snac-24khz.gguf`), downloads retomáveis via Cloudflare R2 / Hugging Face com verificação SHA-256 e tela **Laboratório Neural (GGML)** em Configurações.
- **Navegação:** barra inferior compacta somente com ícones.
