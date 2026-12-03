# PLAN.md — Próximas Evoluções do Pudinzinho

Documento de arquitetura e design para a evolução das lembranças no **Pudinzinho Android**:
1. **Cartões de Lembranças em Glassmorphism com Reprodução no Trecho Exato** (evolução das 60 lembranças criadas pela Marina).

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

### Fase 1 — Catálogo das 60 Lembranças & Cartão Glassmorphism
- [ ] Gerar e validar `app/src/main/assets/memories/catalog.json` com as 60 músicas da Marina, `trackUri`, `imageUrl`, `accentHex` e `startMs`.
- [ ] Implementar `MemoryCatalog` em `:core` / `:app` com testes unitários de parsing e integridade dos 60 itens.
- [ ] Construir o novo cartão Glassmorphism em `MemoriesScreen` (modo escuro/claro, escala de fonte ampliada e telas dobráveis/tablets).
- [ ] Integrar `playFromPosition(trackUri, startMs)` em `SpotifyRepository`, `SpotifyPlayer` e `PudinzinhoViewModel`.
- [ ] Atualizar testes de UI e capturas (`PudinzinhoScreenshotTest`, `NavigationSmokeTest`).
