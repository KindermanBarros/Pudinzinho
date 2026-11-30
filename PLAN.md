# PLAN.md — Próximas Evoluções do Pudinzinho

Documento de arquitetura e design para as duas próximas frentes de experiência no **Pudinzinho Android**:
1. **Cartões de Lembranças em Glassmorphism com Reprodução no Trecho Exato** (evolução das 60 lembranças criadas pela Marina).
2. **Leitor de Ebook & Audiobook Natural On-Device** usando **Kokoro-82M via `sherpa-onnx`**.

---

## 1. Lembranças em Glassmorphism com Play no Trecho

### 1.1 Objetivo de Produto e Design
Substituir a exibição estática das 60 capturas de tela (`assets/memories/musga_1.jpeg` … `musga_60.jpeg`) na aba **Lembranças** por cartões nativos criados pelo próprio Pudinzinho com estética **Glassmorphism sofisticada**, preservando integralmente cada música e trecho escolhidos pela Marina e permitindo **tocar a música diretamente a partir do trecho exibido** ao clicar no cartão.

### 1.2 Pipeline de Dados e Catálogo Offline (`catalog.json`)
Para manter funcionamento instantâneo das lembranças mesmo offline e sem consultas repetitivas à API:

1. **Extração Fiel das 60 Lembranças (`musga_1` a `musga_60`)**:
   - Transcrever título, artista e quebras de verso originais de cada uma das 60 imagens do segundo Pudinzinho (`marizitoss/pudinzinho`).
2. **Enriquecimento em Tempo de Preparação (Spotify API + LRCLIB)**:
   - Resolver cada faixa via Spotify Web API (`spotify-api` skill) para obter:
     - `trackUri` (`spotify:track:...`)
     - `title`, `artist`, `album`, `durationMs`
     - `imageUrl` (capa oficial do álbum)
     - `accentColorHex` (cor dominante extraída da arte/cartão original para iluminação ambiente)
   - Cruzar o primeiro verso do trecho com a letra sincronizada (LRCLIB) para gravar o `startMs` exato do trecho (com fallback `0L` caso a faixa não possua timestamps LRC).
3. **Empacotamento Local (`app/src/main/assets/memories/catalog.json`)**:
   - Modelo em `:core`:
     ```kotlin
     data class MemoryCardEntry(
         val id: Int,
         val title: String,
         val artist: String,
         val album: String,
         val excerpt: String,
         val trackUri: String,
         val imageUrl: String?,
         val accentHex: String,
         val startMs: Long,
         val durationMs: Long,
     )
     ```
   - Preservar compatibilidade total com `SharedPreferences("memories")` (`favorite:<id>`) e sorteio em ciclo de 60 itens sem repetição na virada do baralho.
   - Uma vez validado o catálogo e os testes visuais, os 60 JPEGs legados poderão ser removidos ou mantidos apenas como referência histórica.

### 1.3 Arquitetura Visual — Glassmorphism Sofisticado (`MemoriesScreen`)
- **Aura Ambiente Dinâmica**:
  - Camada traseira com manchas suaves (`Brush.radialGradient`) baseadas no `accentHex` da faixa combinadas à paleta *Rosa à meia-noite* (escuro) ou *Blush & Creme* (claro).
- **Superfície de Vidro Fosco**:
  - Em Android 12+ (API 31+): `Modifier.blur(...)` aplicado exclusivamente na camada decorativa de fundo (nunca no texto), sobreposto por superfície translúcida (`Color.White.copy(alpha = 0.09f)` no escuro / `0.62f` no claro).
  - Em API 26–30: fallback elegante com gradiente translúcido acetinado de múltiplas paradas.
  - **Borda Especular Fina (`1.dp`)**: `Brush.linearGradient` diagonal simulando reflexo de luz no topo-esquerdo (`alpha = 0.38f`) suavizando até a borda inferior-direita (`alpha = 0.06f`), cantos arredondados (`28.dp`).
- ** Anatomia do Cartão**:
  - **Cabeçalho**: miniatura da capa do álbum (`48.dp`, cantos `12.dp`), nome da música em destaque e artista em tom secundário.
  - **Corpo**: o trecho escolhido pela Marina com tipografia limpa, entrelinha generosa e destaque poético (rolagem interna suave caso a escala de fonte do sistema esteja ampliada).
  - **Rodapé Sutil**: selo discreto `"Tocar deste trecho · 1:24"` com ícone `PlayArrow` indicando que o cartão inteiro é interativo, além dos botões externos de **Favoritar** (`♡`) e **Outra lembrança**.

### 1.4 Fluxo de Reprodução a Partir do Trecho (`playFromPosition`)
Ao tocar no cartão de lembrança (`onPlayExcerpt(entry)`):
1. **Via Spotify Web API (`user-modify-playback-state`)**:
   - Enviar `PUT /v1/me/player/play` com corpo atômico `{"uris": [entry.trackUri], "position_ms": entry.startMs}` (com fallback automático para `GET /v1/me/player/devices` caso nenhum aparelho esteja marcado como ativo).
   - Atualizar otimisticamente o `PlaybackAnchor` em `entry.startMs` e navegar para `Screen.Player` (ou exibir `MiniPlayer` ativo) já destacando o verso exato na letra sincronizada.
2. **Via `SpotifyAppRemote` Conectado Localmente**:
   - Chamar `playerApi.play(entry.trackUri)` e registrar pendência `pendingSeekTrackUri = entry.trackUri` + `pendingSeekMs = entry.startMs`.
   - Assim que o callback de `PlayerState` confirmar `player.track?.uri == entry.trackUri`, executar `playerApi.seekTo(entry.startMs)` (evitando que o SDK ignore um `seekTo` disparado antes da troca efetiva da faixa).
3. **Conta Desconectada**:
   - Exibir mensagem acolhedora convidando a conectar o Spotify sem perder a lembrança aberta.

---

## 2. Leitor de Ebook & Audiobook Natural (`Kokoro-82M` via `sherpa-onnx`)

### 2.1 Objetivo de Produto e Experiência
Criar dentro do Pudinzinho um espaço íntimo de leitura compartilhada e audiolivros (**Leituras**), combinando um leitor tipográfico confortável com narração neural **100% local e natural (human-like)** movida pelo modelo **Kokoro-82M** rodando no aparelho via **`sherpa-onnx`**, sincronizando texto e voz frase a frase da mesma forma que o Player já sincroniza música e letra.

### 2.2 Suporte a Formatos e Segmentação de Texto (`:core`)
- **Importação Privada (SAF)**:
  - Seleção de arquivos via `ActivityResultContracts.OpenDocument` suportando inicialmente **EPUB** (`.epub`), **Markdown** (`.md`) e **Texto** (`.txt`) — extensível a PDF com camada de texto.
  - Cópia para `context.filesDir/books/<bookId>/` (respeitando `android:allowBackup="false"` do manifesto).
- **Parser de Capítulos e Sentenças (`:core`)**:
  - Parser EPUB leve (leitura do `META-INF/container.xml` → `content.opf` `manifest`/`spine` → capítulos XHTML limpos em parágrafos estruturados, capa e sumário).
  - Segmentador de sentenças sensível a pontuação (`!`, `?`, `.`, `…`, diálogos com travessão `—` e abreviações comuns em PT-BR e EN):
    ```kotlin
    data class BookChapter(val index: Int, val title: String, val paragraphs: List<BookParagraph>)
    data class BookParagraph(val index: Int, val sentences: List<BookSentence>)
    data class BookSentence(val globalIndex: Int, val text: String)
    ```
  - Essa granularidade por sentença garante **baixa latência para começar a falar** (sintetiza a primeira frase em < 400 ms em chips modernos) e **destaque sincronizado frase a frase** na tela.

### 2.3 Motor Neural On-Device: `Kokoro-82M` + `sherpa-onnx`
- **Integração Nativa (`sherpa-onnx` Android)**:
  - Empacotar AAR/JNI oficial do `sherpa-onnx` (`OfflineTts`, `OfflineTtsConfig`, `OfflineTtsModelConfig`, `OfflineTtsKokoroModelConfig`).
  - ABIs: `arm64-v8a` para aparelhos físicos (ex.: Galaxy S24 Ultra) e `x86_64` para emulador de desenvolvimento.
  - Regras R8 em `app/proguard-rules.pro` preservando classes JNI `com.k2fsa.sherpa.onnx.**`.
- **Gerenciamento Sob Demanda dos Pesos do Modelo (`ModelManager`)**:
  - Os artefatos do `kokoro-multi-lang-v1_0` / `kokoro-int8-multi-lang-v1_0` (`model.int8.onnx` ou `model.onnx`, `voices.bin`, `tokens.txt`, `lexicon-*.txt` e `espeak-ng-data/`) somam ~90–300 MB e **não devem ir para o Git nem inflar o APK base**.
  - Criar `KokoroModelManager` (`filesDir/tts/kokoro-82m/`):
    1. Verifica se o modelo já está instalado e íntegro (validação `SHA-256` por arquivo).
    2. Caso ausente, baixa o pacote sob demanda com barra de progresso clara, extrai de forma atômica (diretório `.tmp` → rename) e habilita uso **100% offline** dali em diante.
    3. Permite escolher entre o modelo `int8` (rápido e econômico em RAM/bateria) ou `fp32` (máxima fidelidade), além de opção de remover os arquivos nas Configurações para liberar espaço.
- **Vozes e Idiomas (`Kokoro-82M` v1.0 Multilíngue)**:
  - Suporte nativo às vozes em **Português** (`pf_dora`, `pm_alex`, `pm_santa`) e **Inglês** (`af_heart`, `af_bella`, `am_fenrir`, `bf_emma`, etc.), com detecção automática de idioma do livro ou escolha manual da voz favorita + controle de velocidade (`0.75x` a `1.50x`).

### 2.4 Pipeline de Áudio Contínuo (Zero-Gap Lookahead) e Coexistência com Spotify
- **Síntese com Pré-Busca (Lookahead Queue)**:
  - Uma coroutine dedicada (`Dispatchers.Default.limitedParallelism(1)`) gera o áudio PCM (` sampleRate = 24000 Hz`) da sentença `N` via `OfflineTts.generate(text, sid, speed)`.
  - Enquanto o `AudioTrack` (`USAGE_MEDIA`, `CONTENT_TYPE_SPEECH`) reproduz a sentença `N`, o worker já sintetiza `N + 1` (e `N + 2`) em um `Channel<SynthesizedSentence>(capacity = 2)`:
    - Transição entre frases sem cortes secos, inserindo pausas naturais curtas entre frases (`~180 ms`) e médias na troca de parágrafo/capítulo (`~450 ms`).
    - Se o usuário clicar em outra frase/capítulo ou alterar voz/velocidade, a fila de pré-busca é descartada instantaneamente e a síntese recomeça do novo ponto.
- **AudioFocus, Segundo Plano e Integração com Spotify**:
  - Ao iniciar a leitura narrada: solicita `AudioFocusRequest` (`AUDIOFOCUS_GAIN`) e pausa o `SpotifyPlayer` caso esteja tocando, evitando sobreposição de música e voz.
  - Serviço leve de reprodução (`ForegroundService` tipo `mediaPlayback` + `MediaSession`) para manter a leitura fluida com a tela apagada e controles na tela de bloqueio / notificação (Play/Pause, frase anterior, próxima frase).

### 2.5 Experiência de Leitura e Consistência com o Player do Pudinzinho
- **Interface Adaptativa (`ReaderScreen` + `LibraryBooksScreen`)**:
  - Temas de página: *Rosa à meia-noite* (escuro), *Creme suave* (claro) e *Sépia aconchegante*, com ajuste de tamanho de fonte, entrelinha e fonte serifada/sans-serif de leitura longa.
  - Em telas largas (`maxWidth >= 840.dp`), painel lateral de capítulos aberto ao lado do texto.
- **Mesma Linguagem Gestual do `PlayerScreen`**:
  - **Recolhimento ao rolar**: ao rolar a página para continuar lendo em silêncio ou acompanhando, a barra de controles do audiobook recolhe suavemente deixando apenas o título do livro/capítulo no topo; rolar de volta ao topo (ou tocar no cabeçalho compacto) reexpande os controles.
  - **Clique no trecho para ouvir dali**: tocar em qualquer parágrafo/sentença inicia ou reposiciona a narração da `Kokoro-82M` exatamente naquela frase, destacando-a suavemente no texto.
  - **Arrastar manual vs. acompanhamento automático**: rolar manualmente desativa o auto-scroll e exibe o botão `"Acompanhar leitura"` para retomar o foco na frase falada.
  - **Marcador automático**: salva `bookId`, `chapterIndex`, `sentenceIndex` e posição de rolagem continuamente.

---

## 3. Fases de Implementação e Validação

### Fase 1 — Catálogo das 60 Lembranças & Cartão Glassmorphism
- [ ] Gerar e validar `app/src/main/assets/memories/catalog.json` com as 60 músicas da Marina, `trackUri`, `imageUrl`, `accentHex` e `startMs`.
- [ ] Implementar `MemoryCatalog` em `:core` / `:app` com testes unitários de parsing e integridade dos 60 itens.
- [ ] Construir o novo cartão Glassmorphism em `MemoriesScreen` (modo escuro/claro, escala de fonte ampliada e telas dobráveis/tablets).
- [ ] Integrar `playFromPosition(trackUri, startMs)` em `SpotifyRepository`, `SpotifyPlayer` e `PudinzinhoViewModel`.
- [ ] Atualizar testes de UI e capturas (`PudinzinhoScreenshotTest`, `NavigationSmokeTest`).

### Fase 2 — Fundação do Leitor de Ebooks (`:core` + UI de Leitura)
- [ ] Implementar parser EPUB/TXT/MD e segmentador de capítulos/parágrafos/sentenças em `:core` com cobertura de testes JVM.
- [ ] Criar estante local (`filesDir/books/`), importação via SAF e persistência automática de progresso/marcadores.
- [ ] Construir `ReaderScreen` com tipografia ajustável, sumário de capítulos e recolhimento de cabeçalho na rolagem.

### Fase 3 — Audiobook On-Device com `Kokoro-82M` (`sherpa-onnx`)
- [ ] Integrar `sherpa-onnx` + interface `TtsEngine` (com fake determinístico para testes de UI no CI) e regras ProGuard/R8.
- [ ] Implementar `KokoroModelManager` com download sob demanda, verificação `SHA-256`, seleção de voz (PT-BR / EN) e velocidade.
- [ ] Implementar pipeline `AudioTrack` com fila lookahead de sentenças, sincronização de destaque no `ReaderScreen`, clique na frase para narrar dali, `AudioFocus` e `MediaSession` em segundo plano.
- [ ] Validar build release com R8, lint, consumo de memória e fluidez em aparelho real (`SM-S928B`).
