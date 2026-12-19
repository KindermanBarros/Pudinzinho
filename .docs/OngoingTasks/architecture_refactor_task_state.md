# Refatoração arquitetural de estado e reprodução - ToDo

- Date time: 2026-12-14 11:05 America/La_Paz
- Task objective: Dar à biblioteca um estado de tela independente e encapsular a coordenação entre Spotify App Remote e Web API em `:app`, preservando a sessão única da fila, a integração da janela flutuante e o comportamento atual de reprodução.
- Open questions: None
- Shared dependencies and references: D1. [Fila Inteligente](fila_inteligente_task_state.md) e [contrato da fila](../Playback/queue_sessions.md): usar a validação em aparelho real como referência para extrair a coordenação de reprodução; validação ainda pendente no registro da fila. D2. [Nossa Trilha 2.0](nossa_trilha_task_state.md): mudanças em busca, catálogo e Nossas podem tocar os mesmos fluxos; reler o estado da entrega antes de implementar. D3. [Contexto do projeto](../PROJECT_CONTEXT.md): `AppContainer`, `SpotifyPlayer`, `SpotifyRepository`, `PlaybackCommandRouter` e `PlaybackSession` são pontos existentes de reuso em `:app` e `:core`. D4. [Validação](../VALIDATION.md): comandos, emulador e verificações de Spotify em aparelho real já definidos.
- Sub-tasks:
    - 1 Registrar o comportamento de referência - ToDo
        - Revalidar como `PudinzinhoViewModel` e `PudinzinhoApp` distribuem estado e comandos, como a fila persiste por conta e como a Activity e `FloatingLyricsService` obtêm e liberam a conexão. Conferir os casos cobertos por `PlaybackCommandRouterTest`, `PlaybackSessionTest`, `QueueSessionStoreTest`, `QueuePlaybackApiTest` e `QueueEditorTest`. Usar os resultados da Fila Inteligente para fixar a referência de reprodução e reconciliação antes da extração.
        - Dependencies: See D1, D2, D3, D4
        - Technology and module changes: None.
        - Definition of done:
            - [ ] Responsáveis por estado, persistência, comandos e conexão registrados com o escopo de cada um.
            - [ ] Validação da fila em aparelho real registrada antes da extração de reprodução.
    - 2 Separar o estado de busca e catálogo da biblioteca - ToDo
        - Mover consulta, filtros, paginação, seleção e resultados de busca e catálogo para o estado da biblioteca com escopo compatível com seus destinos. Injetar no ViewModel as dependências usadas pelo fluxo e ligar as ações de reprodução à sessão compartilhada. Mapear `com.spotify.protocol.types.ListItem` para tipos do app na fronteira da integração, preservando navegação, paginação e reprodução do conteúdo do SDK. Revisar `showSharedLikes` e extrair a coordenação entre cache, biblioteca e sincronização se ela continuar misturada com a apresentação.
        - Dependencies: Sub-task 1. See D2, D3.
        - Technology and module changes: Alterar estado e injeção manual em `:app`. Interfaces específicas quando permitirem testar com fakes.
        - Definition of done:
            - [ ] A UI da biblioteca consome seu próprio estado e usa a sessão compartilhada para reprodução e edição da fila.
            - [ ] Busca, paginação, detalhes e a interseção de curtidas em Nossas preservam o comportamento atual.
            - [ ] Os consumidores de catálogo na UI usam tipos do app, inclusive para navegar e tocar itens oriundos do SDK.
    - 3 Encapsular reprodução e sincronização da fila - ToDo
        - Centralizar seleção de transporte, refresh de playback e sincronização da fila numa fronteira compartilhada em `:app`. Reutilizar `PlaybackCommandRouter`, `SpotifyPlayer`, `SpotifyRepository` e `QueueSessionStore`. Encaminhar comandos e observações da Activity e da janela flutuante pelo contrato comum, preservando quando cada consumidor mantém a conexão ativa. Manter os contratos existentes de persistência, revisões, posição e reconciliação de `PlaybackSession`.
        - Dependencies: Sub-tasks 1 and 2. See D1, D3, D4.
        - Technology and module changes: Alterar a coordenação de reprodução em `:app`. Reutilizar o modelo de sessão em `:core` e montar as dependências em `AppContainer`.
        - Definition of done:
            - [ ] Biblioteca, player e mini-player abrem o mesmo editor e compartilham a sessão ao navegar ou voltar ao app.
            - [ ] App Remote funciona sem login Web. Fallback Web, serialização de comandos e autorizações preservam as regras existentes.
            - [ ] O coordenador preserva o comportamento nativo validado na Fila Inteligente. `Fila - Pudinzinho` é uma estratégia separada para avaliar se a fila normal falhar nos testes.
            - [ ] A janela flutuante continua acompanhando reprodução e letras com o ciclo de vida do próprio serviço.
            - [ ] Edições pendentes sobrevivem ao retorno e à recriação, e confirmações antigas ou de outra conta não sobrescrevem a sessão.
    - 4 Validar e entregar para revisão - ToDo
        - Executar os checks aplicáveis de `VALIDATION`, cobrir regressões nas fronteiras extraídas e validar a navegação, a fila, a reconexão e a janela flutuante. Capturar screenshots dos fluxos de UI tocados. Atualizar `PROJECT_CONTEXT` e a documentação dos contratos afetados conforme o que for entregue. Registrar o histórico e encaminhar a tarefa para revisão.
        - Dependencies: Sub-tasks 2 and 3. See D1, D4.
        - Technology and module changes: None.
        - Definition of done:
            - [ ] Resultados de testes, lint, builds e verificações em dispositivo registrados, incluindo checks indisponíveis.
            - [ ] Documentação revisada e tarefa em `InDevReview`.

## Escopo adiado

Reorganização geral de pacotes (`feature/*`, `floating` e design system), novos módulos Gradle, adoção de Hilt, criação de uma camada `domain` e consolidação de `docs/` com `.docs/` ficam para decisões futuras. Eventual preenchimento automático da fila depende de requisito próprio. A aplicação automática das edições já faz parte do contrato da fila.
