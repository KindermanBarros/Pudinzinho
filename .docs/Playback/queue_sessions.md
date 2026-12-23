# Fila Inteligente

## Ordem exibida

O player, o mini-player e Nossa Trilha abrem o mesmo QueueEditor. A Web API informa a faixa atual e as próximas em uma resposta de [consulta da fila](https://developer.spotify.com/documentation/web-api/reference/get-queue). A leitura também verifica a faixa no player. O app não completa a fila com a ordem presumida do álbum ou da biblioteca.

A tela aberta em primeiro plano atualiza ao voltar, ao mudar a faixa, o contexto, a conexão ou o dispositivo e a cada 15 segundos. A consulta manual permite atualizar antes disso. Uma leitura vazia válida limpa as próximas. Falhas sinalizam dados desatualizados. A API respeita Retry-After. Ao receber QUOTA_EXCEEDED, o editor interrompe consultas periódicas até uma atualização manual ou mudança de conta.

Sem login Web, o SDK ainda permite mostrar a faixa atual e enviar uma inserção nativa. Fora da playlist gerenciada, Adicionar à fila usa uma única via por tentativa. O app confere a fila após a resposta e evita repetir inserções incertas.

## Edição

1. A primeira edição fora do contexto gerenciado fica em prévia. O usuário confirma a troca de contexto. Apenas as faixas exibidas entram na cópia. A ativação pode retomar a reprodução pausada.
2. ManagedQueue usa o ID de Fila - Pudinzinho guardado por conta Spotify em QueueSessionStore. Uma nova playlist privada é criada quando não há ID. O nome não identifica o destino. O app verifica ID, proprietário, privacidade e versão antes de editar. Salvar playlist continua criando uma cópia separada.
3. O início explícito usa o contexto privado, o dispositivo ativo, o índice e a posição atual. Um salto solicitado começa na posição zero. O app não desliga aleatório ou repetição nem reativa um contexto por conta própria.
4. Com o contexto ativo e a ordem compatível, os gestos são agrupados por 700 ms. A playlist completa é lida em páginas. O editor distingue a janela observada da continuação da playlist. PlaybackSession identifica ocorrências por ID. O histórico e a faixa atual ficam protegidos ao limpar.
5. Movimentos simples usam posições e snapshot_id. Inserções contíguas usam posição. A remoção por URI só é usada se não atingir ocorrências mantidas. Outras edições usam substituição com lotes de até 100 itens e conferência do prefixo. Uma substituição em vários pedidos não é atômica. Uma falha pode deixar parte da playlist atualizada.
6. A gravação é conferida pela leitura dos itens. A fila real vem de uma nova consulta independente. Se houver divergência, a ordem do player prevalece. A retomada explícita só é oferecida quando a faixa atual identifica uma posição única. Inserções manuais e reprodução automática ainda podem afetar as próximas faixas.

Rascunhos são temporários. Uma alteração externa incompatível invalida a prévia. A troca de conta limpa o estado em memória. O app preserva registros locais antigos sem executá-los. Nenhuma leitura cria playlists ou inicia reprodução.

## Validação

QueuePlaybackPolicyTest cobre posições, repetições e equivalência de operações incrementais. QueuePlaybackApiTest usa HTTP simulado e armazenamento isolado para verificar cópia, versão, contexto, divergência e lotes. QueueEditorTest cobre ações por ocorrência e confirmações. Consulte [VALIDATION](../VALIDATION.md) e o [plano](../OngoingTasks/fila_inteligente_task_state.md).

Em aparelho autorizado, comparar a faixa seguinte de fato com a ordem exibida após mover, excluir, limpar e inserir. Verificar avanço natural, pausa, posição, aleatório, repetição, transferência, inserção manual, mudança externa e reconexão. A atualização imediata do player após editar uma playlist não está garantida.
