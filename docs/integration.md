# Integração da primeira versão Android

## Escopo da PR #1

A entrega é a fundação nativa: identidade visual original, lembranças offline, reconhecimento das duas contas, OAuth PKCE, App Remote, busca, biblioteca e acompanhamento de letras por linha. O plano das próximas funcionalidades permanece em `docs/plan.md`.

## Checks antes de integrar

Os dois jobs do workflow Android devem passar no mesmo commit final da PR:

- `build`: checksum do SDK oficial; testes JVM de core e rede; APK debug; compilação do APK de testes; lint; compilação release com R8; relatório de assinatura.
- `ui`: testes em Android 15/API 35, abertura do aplicativo real, navegação e restauração após recriar a Activity, além das capturas claras/escuras e de lembranças.
- `Verify exported screenshots`: exige os três PNGs esperados na saída adicional do AGP. Relatórios HTML sozinhos não satisfazem essa verificação.

A concorrência usa o nome da branch tanto em push quanto em PR. Uma execução mais recente substitui a duplicada, e os testes de interface aguardam o build passar. Branches e PRs do próprio repositório podem atualizar o cache de dependências; PRs de forks usam cache somente para leitura.

## Configuração Spotify no CI

`SPOTIFY_CLIENT_ID` pode ser uma variável **ou um secret** de Actions, com o mesmo nome. Se ambos existirem, a variável tem prioridade. O passo `Check Spotify configuration` informa somente se a configuração existe; a validação de formato é feita pelo Gradle.

O secret `ANDROID_DEBUG_KEYSTORE_BASE64` é opcional. Quando presente, o workflow decodifica a chave para um arquivo temporário e passa seu caminho explicitamente ao Gradle. Senhas e alias seguem o padrão debug do Android. O arquivo nunca é publicado como artefato.

No Spotify Dashboard, conferir package `com.kinderman.pudinzinho`, redirect `pudinzinho://spotify/callback`, as duas contas autorizadas e o SHA-1 que consta em `signing-report.txt` para o APK efetivamente instalado.

## Artefatos para revisão

- `pudinzinho-debug-<run>`: APK instalável.
- `validation-reports`: testes JVM, lint e `signing-report.txt`.
- `ui-screenshots`: PNGs exportados pelo TestStorage/AGP e relatórios dos testes instrumentados.

O release compilado pelo CI é usado para verificar o processamento R8; não configura publicação nem assinatura release.

## Correções desta revisão

- Substituir coleta ADB após a desinstalação por TestStorage, coletado pelo AGP durante os testes.
- Aceitar Client ID configurado como secret ou variável.
- Usar as regras de consumidor do AAR, sem preservar todo o SDK e seu adaptador Jackson opcional. O aplicativo usa Gson; somente referências opcionais Jackson e a anotação estática ausente são dispensadas no R8.
- Propagar falhas durante a leitura do corpo HTTP, sem deixar a coroutine suspensa.
- Cancelar a consulta de playlists ao desconectar a conta.
- Desconectar e congelar o progresso quando a assinatura de eventos do player falhar.
- Preservar o intent de lançamento da Activity e guardar o hash do último callback consumido, evitando sua repetição após recriação sem alterar a identificação da Activity pelo Android.

## Verificação em aparelho com as contas reais

Os testes automatizados não autorizam contas pessoais. Antes de considerar a integração Spotify validada no aparelho, verificar separadamente para Kinderman e Lyndsay: login, retorno ao app, restauração de sessão, conexão App Remote, reprodução, pausa/seek, letra e biblioteca. Os resultados de build e interface não substituem essa etapa.

## Próxima entrega

Dedicações entre celulares e recomendações personalizadas continuam pendentes. O vínculo do casal é fixo; o backend futuro precisa autorizar as duas identidades no servidor, sem depender exclusivamente da lista de IDs no APK. Não antecipar essas funcionalidades como concluídas ao integrar esta fundação.
