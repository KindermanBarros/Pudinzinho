# Fila Inteligente - InDevReview

- Date time: 2026-12-23 12:46 America/La_Paz
- Task objective: Usar a fila do Spotify como única referência de ordem e conteúdo. Acompanhar alterações externas e enviar comandos explícitos sem reconstruir a reprodução ao sincronizar.
- Open questions: None. O usuário confirmou a playlist privada. A troca de contexto exige confirmação explícita. A continuidade em aparelho físico continua pendente de verificação.
- Shared dependencies and references:
    - D1. [Consulta](https://developer.spotify.com/documentation/web-api/reference/get-queue) e [inserção](https://developer.spotify.com/documentation/web-api/reference/add-to-queue) já integradas em SpotifyRepository. SpotifyAuth já solicita user-read-playback-state e user-modify-playback-state. A inserção Web requer Premium. Não há operação pública documentada de edição por índice.
    - D2. [App Remote PlayerApi](https://spotify.github.io/android-sdk/app-remote-lib/docs/com/spotify/android/appremote/api/PlayerApi.html), SpotifyPlayer e PlaybackCommandRouter existentes fornecem eventos e comandos serializados. [Limites da Web API](https://developer.spotify.com/documentation/web-api/concepts/rate-limits) condicionam a frequência de leitura.
    - D3. [Sessão existente](../Playback/queue_sessions.md), SharedPreferences por conta, JUnit, MockWebServer e testes Compose já disponíveis. Sem novos módulos, bibliotecas ou escopos previstos. Escrever e executar primeiro o teste que reproduz cada falha.
    - D4. [Atualizar itens](https://developer.spotify.com/documentation/web-api/reference/reorder-or-replace-playlists-items), [remover itens](https://developer.spotify.com/documentation/web-api/reference/remove-items-playlist) e [tocar contexto](https://developer.spotify.com/documentation/web-api/reference/start-a-users-playback). SpotifyRepository já oferece replacePlaylistTracks e playContext. QueueSessionStore guarda o ID por conta. SpotifyAuth solicita playlist-read-private e playlist-modify-private. Integração implementada com a playlist privada Fila - Pudinzinho. A API não garante propagação imediata ao player.
- Sub-tasks:
    - 6 Separar a fila observada da sessão salva - InDevReview
        - Em SpotifyRepository, ler currently_playing e queue na mesma resposta. Separar sucesso vazio, resultado parcial, indisponibilidade e falha. Em AppUiState e PudinzinhoViewModel, substituir a ordem inteira a cada leitura válida. Remover da fila ao vivo a expansão por contextTracks, a ordem presumida por seedQueueFromList e a reaplicação automática de pendências. Preservar dados antigos isolados por conta, sem executá-los.
        - Dependencies: See D1, D3.
        - Technology and module changes: Changed :app. Reutilizar PlaybackSession de :core sem alterar o módulo. Restringir PlaybackSession ao estado local necessário e revisar QueuePlaybackPolicy. Manter a reprodução explícita de coleções.
        - Definition of done:
            - [x] A, B, A permanece A, B, A. Itens sem metadados mantêm a posição. Uma fila vazia válida limpa as próximas. Uma falha mantém a última leitura identificada como desatualizada.
            - [x] Restaurar o processo com edições antigas ou abrir uma playlist grande não dispara playSequence, inserções ou criação de playlist.
    - 7 Acompanhar mudanças do Spotify - InDevReview
        - Atualizar ao abrir, voltar ao primeiro plano com a fila visível, reconectar ou mudar faixa, contexto ou dispositivo. Agrupar eventos simultâneos e lembrar uma atualização solicitada durante a leitura. Enquanto a fila estiver visível e ativa, consultar inicialmente a cada 15 s para detectar edições sem troca de faixa. Oferecer atualização manual. Cancelar o ciclo ao fechar ou sair do primeiro plano.
        - Dependencies: See D1, D2, D3 e etapa 6.
        - Technology and module changes: Changed :app. Reusar os observadores do player e ajustar o intervalo após medir requisições.
        - Definition of done:
            - [ ] Uma edição externa durante pausa aparece na próxima consulta. Respostas antigas de outra conta, dispositivo ou faixa não substituem a leitura atual. Trocar conta limpa a exibição anterior.
            - [x] Sem login Web, mostrar a faixa do SDK e indicar que as próximas estão indisponíveis. Respeitar Retry-After e suspender tentativas automáticas se a cota se esgotar.
    - 8 Confirmar comandos pela leitura seguinte - InDevReview
        - Substituir a confirmação otimista de fastAppendQueue por envio único via SDK ou Web para a sessão ativa. Mostrar o envio separadamente e consultar de novo após a resposta. Se houver atraso, permitir uma releitura adicional limitada. Em timeout ou duplicata ambígua, indicar que não houve confirmação e nunca repetir a inserção automaticamente.
        - Dependencies: See D1, D2 e etapa 7.
        - Technology and module changes: Changed :app. Reusar o roteador e manter Tocar agora e os controles nativos separados da sincronização.
        - Definition of done:
            - [ ] Um toque gera no máximo uma inserção, inclusive se a conexão cair após o envio. A posição exibida vem do Spotify. Um segundo toque intencional pode adicionar outra ocorrência.
    - 9 Editar a sequência por playlist privada do Spotify - InDevReview
        - Sem Spotify no emulador, manter a troca sempre explícita. Testar em sessão autorizada com A tocando e B, C a seguir. Mover C antes de B na playlist ativa, consultar a fila e ouvir a transição. Repetir removendo B e limpando as próximas. Comparar com e sem inserção manual, aleatório, repetição e pausa. Registrar se a troca exige reativar o contexto. Não habilitar aplicação silenciosa sem evidência.
        - Fora do contexto gerenciado, exibir a faixa atual e as próximas observadas que entrarão na cópia. Avisar sobre itens não observados e possível interrupção. Após confirmação, criar ou reutilizar uma única playlist privada identificada por ID e proprietário da conta Spotify. Nunca editar a playlist original ou procurar pelo nome. Bloquear conversão com itens incompatíveis ou leitura desatualizada.
        - Ao ativar, verificar novamente faixa, dispositivo e posição. Usar playContext com índice e position_ms. Se pausado, aguardar retomada explícita. Se já ativo, editar somente a playlist e conferir o resultado sem reiniciar. Nunca mudar aleatório ou repetição automaticamente.
        - Agrupar gestos por 700 ms. Conferir snapshot_id e a ocorrência antes de mover por índice. Para remoção ambígua de repetidas, substituir a sequência preservando as demais ocorrências. Limpar próximas mantém a faixa atual e as anteriores. Usar a playlist completa ao editar, com paginação e verificação de lotes de até 100 itens. Interromper em conflito ou falha parcial e reler antes de nova tentativa.
        - Dentro do contexto gerenciado, adicionar e priorizar via playlist, sem também enfileirar pelo SDK. Manter o envio nativo da etapa 8 fora dele. Confirmar separadamente a gravação da playlist e a ordem observada no player. Se divergirem, exibir a fila real e oferecer reativação explícita, sem ciclos ou promessa de apagar inserções manuais.
        - Manter QueueEditor nos três acessos, ações acessíveis em português, confirmação de Limpar próximas e Salvar playlist independente. Diferenciar alterações pendentes das próximas confirmadas. Ao mudar para outro contexto no Spotify, voltar a acompanhá-lo sem reativar a playlist.
        - Dependencies: See D1, D2, D3, D4 e etapa 8.
        - Technology and module changes: Changed :app. Reusar PlaybackSession para edições temporárias, SpotifyRepository para operações por versão e QueueEditor para a apresentação.
        - Definition of done:
            - [x] Mover, remover apenas a segunda ocorrência de A e limpar próximas preservam a origem. Não há duplicação ao adicionar. Troca de conta ou edição concorrente interrompe a operação.
            - [x] Testar mais de 100 itens, falha entre lotes e edição externa. Uma gravação bem-sucedida com fila divergente nunca aparece como sincronizada.
            - [ ] Registrar em aparelho a próxima faixa real, posição, pausa, contexto, inserções manuais e reprodução automática após limpar. Nenhum reinício ocorre sem ação explícita.
    - 10 Validar e entregar a implementação - InDevReview
        - Executar [VALIDATION](../VALIDATION.md), testes instrumentados apenas no emulador e capturas via adb. Em aparelho com Spotify autorizado, testar inserção, mudanças pelo computador durante pausa, avanço, repetição, aleatório, transferência, reconexão e retorno ao app. Comparar a ordem e a próxima faixa efetivamente tocada. Atualizar README, PROJECT_CONTEXT e queue_sessions, registrar histórico e encaminhar para revisão.
        - Dependencies: See D1, D2, D3, D4 e etapas 6–9. Validação real depende de sessão autorizada e dispositivo disponível.
        - Technology and module changes: None.
        - Definition of done:
            - [x] Registrar resultados, capturas e limitações. Apenas observar ou atualizar preserva pausa, posição e contexto. Nenhum comando automático corrige uma edição externa.

## Validação da playlist privada — 2026-12-23 13:06 America/La_Paz

- Passaram 158 testes unitários, lint debug sem erros (102 avisos, 3 sugestões) e builds debug, AndroidTest e release. Assinatura do APK verificada com apksigner.bat e comparada com a referência do projeto.
- No emulator-5554, passaram 218 testes antes dos ajustes finais do editor e 15 testes de fila na compilação final. [Captura via adb](../Playback/queue_managed.png), com dados simulados.
- A API simulada cobriu posição, troca de contexto, edição externa, duplicatas, divergência do player, lotes e interrupção antes do segundo lote. O emulador não tinha Spotify. Validar continuidade, limites reais, transferência e inserção nativa em aparelho autorizado.

## Plano anterior e evidências

O registro abaixo documenta a implementação anterior. A etapa 6 foi replanejada. A aplicação automática após 700 ms e a reconstrução local deixam de orientar a fila ao vivo.

- Date time: 2026-12-12 13:54 America/La_Paz
- Task objective: Replace the transient editable sequence with a durable occurrence-based session and queue editor, then coordinate supported playback with explicit synchronization, recovery and conflicts.
- Open questions: Q1. Commit UX → automatically after a short pause (user confirmed). Q2. Playback strategy → finish and test the normal queue with native Spotify behavior where possible (user confirmed). Q3. If that approach fails on device, review the separate `Fila - Pudinzinho` playlist approach with the developer.
- Shared dependencies and references: D1. [Specification and delivery backlog](feature_delivery_task_state.md), feature 10; roadmap order explicitly selected by user. D2. Existing QueueDraft, QueueDraftPanel, AppUiState, PudinzinhoViewModel, SpotifyPlayer, PlaybackCommandRouter and SpotifyRepository: preserve integration, replace transient queue behavior incrementally. D3. Existing :core/JUnit, app SharedPreferences/JSON and Compose instrumentation: pure session tests, account-scoped local persistence and device UI validation; no new libraries or modules.
- Sub-tasks:
    - 1 Implement and test local occurrence/session engine - InDevReview
        - Write failing :core tests for repeated URI occurrence IDs, priority insertions, reorder/remove, undo, original-order restoration, clear, shuffle, cursor/history, revision and stale acknowledgment protection. Implement immutable desired/confirmed state with stable occurrence IDs and bounded validation. No remote action depends on pending Q1/Q2.
        - Dependencies: See D1, D2, D3.
        - Technology and module changes: Changed :core responsibilities to include playback queue/session logic; update PROJECT_CONTEXT with delivered behavior. No new dependency.
        - Definition of done:
            - [x] Red/green tests cover duplicates, history, edits, priority and stale results.
            - [x] Local edits remain distinct from confirmed remote state.
    - 2 Persist and connect sessions - InDevReview
        - Persist account-scoped sessions using existing local storage, reject malformed input without replacing valid state, retain pending edits across process death and save interrupted playback position/pause/source. Wire ViewModel operations and playback observations into the session engine; avoid per-second writes and duplicate observers. Unit/instrumented tests cover restoration and account changes.
        - Dependencies: See D2, D3; sub-task 1.
        - Technology and module changes: Changed :app data/spotify and state; existing private SharedPreferences/JSON only. Update TECH_STACK and PROJECT_CONTEXT for actual persistence contracts.
        - Definition of done:
            - [x] Session edits/restoration preserve occurrence IDs, source, cursor and revision.
            - [x] Account changes isolate state and malformed storage is handled visibly.
    - 3 Implement serialized playback synchronization - InDevReview
        - Keep one queue throughout the app. Route additions and priority insertions through the session and reconcile Spotify observations into it. Prefer native contexts and offsets. Rebuild with a direct URI sequence when required. Serialize and coalesce changes, preserve pause and position, and reconcile ambiguous failures before retry. External changes become adopted state or visible conflicts.
        - Dependencies: See D2 and sub-tasks 1–2.
        - Technology and module changes: Changed existing SpotifyRepository/router/ViewModel coordination; no new API library selected. Record confirmed strategy and request behavior in linked project documentation.
        - Definition of done:
            - [ ] Mid-playback edits, timestamp start, track 25, unavailable tracks and duplicates tested.
            - [ ] Offline/rate-limit/ambiguous errors retain local edits and offer retry/discard.
            - [ ] Device transfer, shuffle/repeat and external edits do not start a command loop.
    - 4 Add global queue editor - InDevReview
        - One global `QueueEditor` sheet is wired from library, expanded player and mini-player; `QueueDraftPanel`, `queueDraft` state and the separate native-queue screen are removed; unified menu exposes `Tocar agora`, `Tocar a seguir` and `Adicionar à fila`. Remaining UX polish to close in sub-task 5: `CONTINUAR OUVINDO` section, confirmation dialog on `Limpar próximas`, and Compose/adb screenshot verification.
        - Dependencies: See D2, D3; sub-tasks 1–3 and Q1.
        - Technology and module changes: Changed :app player/components/library UI; resource-backed Portuguese strings; preserve current navigation and theme.
        - Definition of done:
            - [x] Queue opens/closes without resetting lyrics or stopping playback.
            - [ ] Editor operations, clear-queue confirmation and accessibility covered by Compose tests and adb screenshots.
    - 5 Validate and hand off - ToDo
        - Run VALIDATION unit/lint/debug/test/release/connected checks, applicable integration tests and actual Spotify playback on connected phone. Update README, PROJECT_CONTEXT and TECH_STACK where applicable, append history and move to InDevReview with unavailable checks named. Only then start Nossa Trilha implementation.
        - Dependencies: Sub-tasks 1–4; connected Android phone and authorized Spotify session.
        - Technology and module changes: Documentation for actual delivered changes only.
        - Definition of done:
            - [ ] Required checks and screenshots recorded; limitations explicit.
            - [ ] Task InDevReview, history appended; developer alone approves Done.
    - 6 Preserve native collections, resume synchronization and streamline the editor - InProgress
        - Keep Spotify playlist and album playback in native context. Preserve the seeded queue on partial observations and resume pending synchronization when the app returns. Continue with native queue operations and the existing direct URI sequence when a rebuild is required. Keep the local session as the source of truth and retain edits when a direct update is unavailable or exceeds its limit.
        - Dependencies: Existing SDK playback, Web queue reconciliation, PlaybackSession and Compose editor.
        - Technology and module changes: Existing `:app` controller and UI. No added dependency.
        - Definition of done:
            - [ ] Album and playlist playback retain their ordered collection unless filters or shuffle change it.
            - [ ] Pending edits and observed changes are reconciled on re-entry. Editor regression tests and a screenshot cover the simplified layout.
            - [ ] On a real device, reorder and remove the next item after an SDK queue insertion. Record actual playback order, whether a removed item returns, and whether the original context, pause state and position survive.
            - [ ] Verify native skip and resume, duplicate occurrences, and changes made directly in Spotify. Record which operations preserve the intended behavior.
            - [ ] Verify that an unavailable Web API or an oversized URI sequence leaves edits pending and creates no playlists.

## Validação da fila normal — 2026-12-14 11:26 America/La_Paz

- Passaram 140 testes unitários, lint debug e os builds de debug, testes instrumentados e release.
- Passaram 16 testes instrumentados selecionados no emulador, cobrindo o editor, o acesso por Nossa Trilha sem login Web, a persistência e os payloads da API com fixtures. A captura local `captures/queue-normal-2026-12-14.png` mostra o editor aberto a partir de Nossa Trilha.
- A validação com reprodução real do Spotify permanece pendente. Apenas o emulador estava conectado, sem o app Spotify. `Fila - Pudinzinho` permanece como estratégia separada a avaliar caso a fila normal falhe nessa validação.
