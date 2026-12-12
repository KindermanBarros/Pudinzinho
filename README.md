# Pudinzinho ♡

Android nativo em Kotlin e Jetpack Compose, feito para Kinderman e Lyndsay.
O primeiro Pudinzinho foi criado por Kinderman; o segundo, pela Lyndsay. Este é o terceiro, evoluindo o [segundo Pudinzinho](https://github.com/marizitoss/pudinzinho) com a mesma ilustração, fonte Pixelify Sans e os 60 cartões de lembranças.

## Primeira entrega

- Identidade blush/creme/framboesa, tema escuro ameixa por padrão e navegação adaptativa (barra no celular, trilho em telas largas).
- Lembranças da Marina: 60 cartões nativos em vidro fosco, trechos e capas offline, favoritos e sorteio sem repetição; toque para ouvir no trecho sincronizado.
- OAuth Spotify com Authorization Code + PKCE, verificação de state, renovação e armazenamento AES-GCM com Android Keystore.
- Reconhecimento das duas contas predefinidas depois de consultar `/me`.
- Spotify App Remote **real**, versão 0.8.0: reprodução, pausa, navegação, busca de posição e reconexão pelo ciclo de vida. A [fila única em desenvolvimento](.docs/Playback/queue_sessions.md) abre pela biblioteca, player e mini-player; permite reordenar, priorizar, remover, desfazer e restaurar alterações salvas por conta.
- Recentes, mais tocadas e listas fornecidas pelo SDK sem login na Web API; busca completa e biblioteca com playlists colaborativas permanecem opcionais.
- Erros da API distinguem cota esgotada (`QUOTA_EXCEEDED`) de limite temporário e mostram `Retry-After` em segundos; falhas da consulta de reprodução ficam visíveis nas configurações.
- Letras Unison por ID Spotify (TTML), depois LRCLIB (Lyricsfile/YAML ou LRC), M-Provider (somente por palavra), NetEase (YRC/LRC) e lyrics.ovh. Prioridade entre as fontes: por palavra, por verso, texto; sem resultado, letra indisponível. Relógio monotônico, rolagem automática e ajuste por faixa. [Fontes e formatos](.docs/Lyrics/lyrics_sources.md).
- Tela inicial com now playing e insights dos sete dias em cartões foscos: minutos acompanhados, comparação do casal, músicas/artistas em comum e rankings. Observações SDK funcionam sem login Web; dados importados do Spotify entram apenas na apresentação, mantendo fontes separadas no armazenamento. A cobertura não representa o histórico completo do Spotify. [Dados e limites](.docs/Listening/sdk_statistics.md).
- GitHub Actions: testes, lint, APK debug e testes de interface com capturas.

## Contas

| Pessoa | Spotify ID |
|---|---|
| Kinderman | `31owpvi6woahif2uq4jcpu6q2r5m` |
| Lyndsay | `lyndsay000` |

A lista local personaliza a experiência e rejeita outros perfis no cliente. A sincronização entre os dois aparelhos usa login Google (Credential Manager + Firebase Auth REST) restrito a `kindbarros@gmail.com` e `lyndsaym49@gmail.com` com correspondência obrigatória à conta Spotify, gravando apenas no Firestore (`pudinzinho`, `southamerica-east1`, billing desativado). Nenhuma senha, token ou Client Secret é incluído no código. [Backend compartilhado com Lite](.docs/WeeklyRecap/firebase_sync.md).

## Abrir e executar

1. Abra a raiz no Android Studio com JDK 17 e Android SDK 37. Android mínimo: 8.0 (API 26).
2. Copie `local.properties.example` para `local.properties`, preservando `sdk.dir` caso o Android Studio já o tenha criado.
3. Preencha `SPOTIFY_CLIENT_ID` com o Client ID da aplicação Spotify. Também pode usar a variável de ambiente ou `-PSPOTIFY_CLIENT_ID=...`.
4. No Spotify Developer Dashboard configure:
   - Package: `com.kinderman.pudinzinho`.
   - Redirect URI exata: `pudinzinho://callback`.
   - Fingerprint SHA-1 das assinaturas usadas no teste (`./gradlew :app:signingReport`).
   - As duas contas no acesso de usuários do aplicativo.
5. Instale o Spotify no dispositivo e conecte nele a mesma conta usada no Pudinzinho.
6. Execute `./gradlew :app:installDebug` ou use Run no Android Studio.

Sem Client ID, o aplicativo compila e abre as lembranças e as configurações. Ao solicitar conexão, informa a configuração pendente. A primeira autorização usa o navegador e retorna ao aplicativo. O App Remote poderá pedir autorização adicional.

## Build e testes

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:assembleRelease
./gradlew :app:connectedDebugAndroidTest
```

APK de entrega R8: `app/build/outputs/apk/release/app-release.apk`, assinado com a chave permanente. Debug continua disponível para desenvolvimento.

O workflow Android valida a assinatura fixa de `config/debug-signing.sha1` antes de disponibilizar qualquer APK. O workflow Android compartilha o grupo de concorrência entre push e PR para evitar builds duplicados da mesma branch. O job de interface roda após o build. Executa em pushes para main e branches feat/fix/bug/docs, em PRs e manualmente. Configure a variável ou o secret de repositório `SPOTIFY_CLIENT_ID` para gerar APKs com conexão habilitada. O Client ID é público; não configure Client Secret.

O artefato `pudinzinho-release-<run>` contém o APK release minificado e é usado na publicação GitHub. `pudinzinho-debug-<run>` fica para desenvolvimento; o mapping R8 está nos relatórios. Capturas são exportadas pelo TestStorage/AGP antes da desinstalação dos aplicativos de teste; o CI verifica que os três PNGs esperados existem e são válidos. `ui-screenshots` contém capturas claras/escuras e de lembranças. Os APKs debug usam a assinatura do ambiente de build; registre o fingerprint correspondente para testar o App Remote. O relatório `signing-report.txt` fica em `validation-reports`.

A assinatura permanente está fixada em `config/debug-signing.sha1`:

`23:15:E6:17:B9:2A:4A:6B:7B:C3:C6:5F:F4:89:D6:3B:4D:90:BF:01`.

O secret `ANDROID_DEBUG_KEYSTORE_BASE64` é obrigatório para os builds distribuíveis do CI e deve conter o keystore permanente, com alias `androiddebugkey` e senha `android`. O CI rejeita qualquer outra chave, nunca gera substituta e verifica a assinatura do APK pronto antes do upload. O job de testes de interface usa um APK separado que não é distribuído.

A chave permanente foi gerada uma única vez e entregue ao proprietário com backup. Preserve o keystore e seu Base64 fora do Git. O script `bash scripts/create-debug-keystore.sh /caminho/pudinzinho-fixed.keystore` valida uma cópia existente e grava seu Base64 em `.local/debug.keystore.base64`; ele não gera outra chave.

A assinatura é diferente das releases antigas, que usavam chaves temporárias. A migração para a primeira versão com a chave permanente pode exigir desinstalar o APK anterior e cadastrar este novo SHA-1 no Spotify Dashboard uma única vez. As versões seguintes devem reutilizar a mesma chave.

## Variáveis e secrets do GitHub

| Tipo | Nome | Necessidade |
|---|---|---|
| Variable ou Secret | `SPOTIFY_CLIENT_ID` | Habilitar a conexão Spotify no APK do CI. |
| Secret | `ANDROID_DEBUG_KEYSTORE_BASE64` | Obrigatório no CI: keystore permanente, com o SHA-1 fixado. |

Não configurar Client Secret, senhas das contas ou tokens Spotify. O app usa PKCE e mantém a sessão no dispositivo.

## Organização

- `core/`: modelos das duas contas, PKCE, parser LRC e relógio/timeline, com testes JVM.
- `app/.../data/`: subpacotes `auth/`, `network/`, `preferences/`, `spotify/`, `lyrics/` e `memories/`.
- `app/.../ui/`: subpacotes `theme/`, `components/`, `navigation/`, `state/`, `home/`, `memories/`, `library/`, `player/`, `settings/`, `share/` e `floating/`.
- `app/src/main/assets/memories/`: 60 cartões originais.
- `docs/plan.md`: fluxo, requisitos e sequência de entregas.

Dependências são fixadas em `gradle/libs.versions.toml`. O SDK oficial está em `app/libs`, com checksum e atribuição em `docs/third-party.md`. A primeira versão usa um container explícito de dependências e SharedPreferences para configurações pequenas; Room e o backend entram quando forem necessários aos dados compartilhados.

## Próximas entregas

- Dedicações sincronizadas entre os dois celulares.
- Preferências musicais e recomendações personalizadas.
- Seleção persistente de playlists do casal e link do Match/Blend.
- Detalhes/edição de playlists e seleção de trechos.
- Novos provedores, suporte TTML e busca manual de correspondência.
- Mais validação em tablet, dobrável, fonte ampliada e aparelho real com as duas contas.

## Créditos

Ilustração e cartões: projeto original de [marizitoss](https://github.com/marizitoss/pudinzinho), mantidos como parte do presente do casal. Pixelify Sans: licença OFL incluída em `docs/licenses`. SDK Spotify: licença incluída no mesmo diretório.

A preparação para merge e os critérios de validação estão em [docs/integration.md](docs/integration.md).

### Letra flutuante

A janela usa a paleta do app e letras grandes. Arraste o cabeçalho para mover, faça pinça ou arraste as bordas para redimensionar. Expandir aumenta a janela e a fonte; minimizar mantém um pudim circular arrastável, e tocar nele restaura a letra. Tamanho e posições ficam salvos. O SDK acompanha música, pausa e posição mesmo fora do app enquanto a sobreposição está ativa; a API é o fallback quando o SDK está desconectado. Desativar a letra encerra o serviço.

O compartilhamento de música usa um único ícone e envia o cartão PNG junto com o link. O trecho exporta até quatro versos da aba ativa: original ou tradução. A capa é recuperada na exportação quando não está em cache. A navegação usa ícones com descrições de acessibilidade; o cabeçalho recolhido mantém os controles anterior, play/pausa e próxima ao lado do título.

No modo de letra completa da janela flutuante, o verso atual fica destacado e a rolagem acompanha a música, incluindo seeks e o ajuste de sincronização.

O X fecha apenas a janela flutuante. O modo permanece ativo e a notificação permite reabrir a letra com um toque; desativar continua disponível na notificação e nas configurações.

Se a API não encontrar um dispositivo, os comandos compatíveis tentam a conexão do SDK antes de mostrar erro. A recuperação automática é silenciosa; a autorização do Spotify só abre pela ação explícita de conectar.

O fundo do player usa cópias da própria capa, distorcidas e desfocadas, com movimento lento, transição entre álbuns e contraste para leitura. Sem capa, usa um fundo neutro. A capa permanece no card de letras; compartilhar/configurações ficam nesse card, e a barra superior sai da tela do player. Mini-player e navegação compacta usam vidro translúcido sobre o mesmo fundo.

Os controles inferiores usam 78% de opacidade no tema escuro e 84% no claro; desaparecem após 5 segundos sem interação ou ao rolar para baixo e voltam ao rolar para cima. O cabeçalho fixo exibe título, artista e álbum. A letra usa relógio por quadro e posição/velocidade reais. TTML, Lyricsfile e Enhanced LRC usam os tempos fornecidos; letras só por linha destacam o verso inteiro, sem inventar tempos por palavra. O brilho deixa as letras em destaque colorido; pausas aparecem como `...`. A latência de áudio continua estimada, com ajuste manual de 100 ms. O mini-player avança ao deslizar à esquerda e volta à faixa anterior à direita.

O cartão PNG usa o mesmo shader de fundo em um quadro fixo, com alternativa fosca sem capa. Contribuições de letra aceitam texto e tempos LRC opcionais: adicionar, revisar e enviar ao LRCLIB. Os rascunhos persistem no aparelho; falhas de envio permitem tentar novamente.

No player, deslize a letra para a esquerda para tradução ao português no aparelho com ML Kit; os modelos são baixados sob demanda. A tradução mantém os tempos dos versos e projeta proporcionalmente o destaque de palavras, sem alinhamento linguístico. Intervalos instrumentais respeitam os fins de palavra/verso e marcadores vazios fornecidos. O preenchimento para no fim informado e o intervalo aparece como `...`, inclusive no encerramento da faixa. Sem fim explícito, usa-se o próximo tempo disponível; a cadência cantada não é estimada e o áudio não é analisado. Letras Unison levam links da fonte e do colaborador no player, na janela flutuante e no compartilhamento.

A página inicial usa cartões foscos de largura inteira para resumo, comparação, faixas em comum, atividade e sincronização ([guia de design](.docs/DesignSystem/design_guide.md)). O JobScheduler agenda os insights a cada 6 horas, em horário inexato decidido pelo Android, com rede e bateria suficiente; a atualização manual pode continuar após fechar a tela e respeita 15 minutos entre tentativas e o `Retry-After`. Cada importação faz uma única consulta de recentes (`limit=50`), sem paginação automática nem consultas extras de metadados por faixa. Google e Spotify correspondentes permitem sincronizar o histórico importado pelo Firestore; observações SDK conservam sua sincronização Google independente. As fontes ficam separadas no armazenamento e unidas só para exibição, sem duplicar reproduções correspondentes. “Nossas” cruza as curtidas recebidas; exportar/importar continua disponível. Sem backend próprio ou billing. O acompanhamento SDK pode continuar em segundo plano com notificação e ação Parar; habilite notificações nas configurações. A troca de ícone preserva a tarefa nos Recentes. A tela inicial prioriza as músicas atuais do casal antes das estatísticas; o controle nas configurações e o cabeçalho Nossa Trilha usam fundo simples. Room mantém até 1.000 músicas (metadados) e um índice de até 1.000 capas JPEG privadas de até 512 px, com limite de 300 MiB e limpeza das menos usadas; só as imagens necessárias ficam na RAM (cache compartilhado de 8 MiB). O cache é preenchido conforme o uso, lido antes do SDK/rede e reutilizado ao reiniciar, sem baixar áudio nem fazer varreduras. Capas ausentes são resolvidas pelo MusicBrainz/Cover Art Archive com cache por álbum, User-Agent e limite global de uma consulta de metadados por segundo; só álbum/artista são consultados e a fonte consta nas configurações.
