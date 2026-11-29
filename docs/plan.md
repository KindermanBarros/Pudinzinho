# Plano do Pudinzinho Android

## Produto

App exclusivo de Kinderman (`31owpvi6woahif2uq4jcpu6q2r5m`) e Lyndsay (`lyndsay000`). Vínculo fixo, sem cadastro público e sem convites. Cada pessoa autoriza sua própria conta Spotify; as dedicações têm a outra pessoa como destinatária.

## Identidade

Preservar ilustração, Pixelify Sans e 60 lembranças do Flutter original. Usar blush, creme e framboesa, superfícies arredondadas, espaçamento generoso e detalhes de coração. Fonte de leitura limpa para letras e mensagens. Tema escuro ameixa, fonte ampliada e layouts adaptativos. Evitar dimensões fixas que recortem conteúdo.

## Fluxo

Boas-vindas → conectar Spotify → reconhecer a conta → início personalizado. Navegação principal: Início, Descobrir, Nós dois e Lembranças. Player e Configurações são destinos adicionais. Restaurar sessão ao reabrir, sem iniciar áudio automaticamente.

## Entrega 1 — Fundação e música

- [x] Projeto Android nativo, Gradle Wrapper, dependências fixadas e CI.
- [x] Tema claro/escuro e navegação com Navigation 3.
- [x] Cartões originais, sorteio por ciclo e favoritos locais.
- [x] OAuth PKCE, sessão criptografada e reconhecimento das duas contas.
- [x] Integração real App Remote com conexão, pausa, busca de posição e comandos.
- [x] Busca Spotify e listagem paginada de playlists.
- [x] Provedores LRCLIB/lyrics.ovh e cache de letras em memória.
- [x] Parser LRC, destaque por linha, rolagem automática e ajuste por faixa.
- [x] Testes do parser, relógio, timeline, PKCE e contas.
- [x] Testes de UI com capturas e artefato APK no workflow.
- [ ] Validar login e reprodução em aparelho com Client ID/fingerprints cadastrados.

## Entrega 2 — Espaço do casal

Identidade de backend separada da autorização Spotify, duas identidades previamente autorizadas, um único espaço de casal e regras verificadas no servidor. Firebase Authentication + Firestore; tokens Spotify permanecem nos respectivos celulares. Não usar campos gravados pelo cliente para conceder privilégios.

Modelos: Partner, MusicPreferences, Dedication, SharedPlaylist e MemoryCard. Dedicação contém ID, faixa, remetente, destinatário, mensagem, trecho e datas. IDs estáveis e gravações idempotentes evitam duplicação em reconexões. Consultas somente do casal e remoção consistente dos dados pessoais.

- [ ] Credenciais/identidades de backend e regras testadas para as duas contas.
- [ ] Preferências individuais e compartilhadas.
- [ ] Dedicar música/trecho e ler a dedicação no outro celular.
- [ ] Persistência local e sincronização de alterações offline.

## Entrega 3 — Biblioteca e descobertas

- [ ] Marcar playlists como pertencentes ao casal, usando Spotify ID como chave.
- [ ] Salvar o link do Match/Blend e permitir abrir/reproduzir o contexto.
- [ ] Detalhes e edição de playlists, com atualização da versão antes de operações dependentes de ordem.
- [ ] Recomendações a partir de preferências declaradas e interações próprias do Pudinzinho.
- [ ] Três seleções: Para você, Para dedicar e Para nós.
- [ ] Obtenção de candidatos, pontuação de relevância, diversidade, deduplicação e explicação da sugestão.

## Entrega 4 — Letras e acabamento

- [ ] Adaptadores adicionais: LiriQo, LrcApi e avaliação do cliente Musixmatch.
- [ ] Parser TTML e destaque por palavra quando existirem tempos nativos.
- [ ] Busca manual de letra, validação por versão/duração e seleção de correspondência.
- [x] Capa no player e miniplayer via SDK.
- [ ] Seleção de trecho e associação dos cartões às gravações.
- [ ] Validação em telas pequenas, tablet, dobrável e escala de fonte ampliada.

## Critérios do acompanhamento da letra

A posição vem do estado real de reprodução. Relógio monotônico interpola entre eventos. Pausa e buffering congelam o progresso; seek ou troca de faixa recalculam o trecho. Uma linha ativa corresponde ao último timestamp menor ou igual à posição ajustada. Letras sem tempos usam leitura estática. Arrastar suspende a rolagem automática; “Acompanhar música” a retoma. Ajuste de atraso é salvo por gravação. Cancelar requisições de faixa anterior e distinguir ausência de letra de erro de rede.

## Validação

Build debug, lint, testes JVM e compilação dos testes instrumentados em cada entrega. CI executa testes de interface e captura imagens. Testes reais cobrem sessão expirada, autorização cancelada, conta diferente, Spotify ausente, reconexão, faixa indisponível e falha de provedor. Backend exige testes de isolamento e sincronização antes de habilitar dedicações entre aparelhos.
