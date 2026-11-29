# Pudinzinho ♡

Android nativo em Kotlin e Jetpack Compose, feito para Kinderman e Lyndsay.
O primeiro Pudinzinho foi criado por Kinderman; o segundo, pela Lyndsay. Este é o terceiro, evoluindo o [segundo Pudinzinho](https://github.com/marizitoss/pudinzinho) com a mesma ilustração, fonte Pixelify Sans e os 60 cartões de lembranças.

## Primeira entrega

- Identidade blush/creme/framboesa, tema escuro ameixa por padrão e navegação adaptativa (barra no celular, trilho em telas largas).
- Lembranças offline com sorteio sem repetição por ciclo e favoritos locais.
- OAuth Spotify com Authorization Code + PKCE, verificação de state, renovação e armazenamento AES-GCM com Android Keystore.
- Reconhecimento das duas contas predefinidas depois de consultar `/me`.
- Spotify App Remote **real**, versão 0.8.0: reprodução, pausa, navegação, busca de posição e reconexão pelo ciclo de vida.
- Busca de músicas e biblioteca com paginação, incluindo playlists colaborativas retornadas pelo Spotify.
- Letras LRCLIB com alternativa lyrics.ovh. Parser LRC, relógio monotônico, destaque por linha, rolagem automática, navegação manual e ajuste de tempo por faixa.
- GitHub Actions: testes, lint, APK debug e testes de interface com capturas.

## Contas

| Pessoa | Spotify ID |
|---|---|
| Kinderman | `31owpvi6woahif2uq4jcpu6q2r5m` |
| Lyndsay | `lyndsay000` |

A lista local personaliza a experiência e rejeita outros perfis no cliente. Não substitui autorização de backend; o serviço compartilhado será implementado em uma próxima etapa. Nenhuma senha, token ou Client Secret é incluído no código.

## Abrir e executar

1. Abra a raiz no Android Studio com JDK 17 e Android SDK 36. Android mínimo: 8.0 (API 26).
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

APK: `app/build/outputs/apk/debug/app-debug.apk`.

O workflow Android valida a assinatura fixa de `config/debug-signing.sha1` antes de disponibilizar qualquer APK. O workflow Android compartilha o grupo de concorrência entre push e PR para evitar builds duplicados da mesma branch. O job de interface roda após o build. Executa em pushes para main e branches feat/fix/bug/docs, em PRs e manualmente. Configure a variável ou o secret de repositório `SPOTIFY_CLIENT_ID` para gerar APKs com conexão habilitada. O Client ID é público; não configure Client Secret.

O artefato `pudinzinho-debug-<run>` contém o APK. Capturas são exportadas pelo TestStorage/AGP antes da desinstalação dos aplicativos de teste; o CI verifica que os três PNGs esperados existem e são válidos. `ui-screenshots` contém capturas claras/escuras e de lembranças. Os APKs debug usam a assinatura do ambiente de build; registre o fingerprint correspondente para testar o App Remote. O relatório `signing-report.txt` fica em `validation-reports`.

A assinatura distribuída deve permanecer igual à da versão **0.1.3**:

`9C:DB:1D:AF:9A:A8:D5:F1:8F:BD:FD:4C:C0:C2:72:9F:F6:4B:49:8F`.

O secret `ANDROID_DEBUG_KEYSTORE_BASE64` é obrigatório para os builds distribuíveis do CI. Ele precisa conter o keystore original dessa versão, com alias `androiddebugkey` e senha debug `android`. O CI rejeita uma chave diferente, nunca gera substituta e confere a assinatura do APK pronto antes do upload. O job de testes de interface pode usar uma assinatura temporária, pois seu APK não é distribuído.

Se você possui o keystore original, execute `bash scripts/create-debug-keystore.sh /caminho/original.keystore` e configure o secret com o arquivo `.local/debug.keystore.base64`. O script apenas valida e codifica a chave existente. Não cria outra.

A chave privada do build 0.1.3 não foi preservada nos artefatos do CI. O APK contém o certificado público, que não permite reconstruir essa chave. Enquanto o keystore original não estiver disponível no secret, novos APKs ficam bloqueados. A release 0.1.3 existente permanece disponível.

## Variáveis e secrets do GitHub

| Tipo | Nome | Necessidade |
|---|---|---|
| Variable ou Secret | `SPOTIFY_CLIENT_ID` | Habilitar a conexão Spotify no APK do CI. |
| Secret | `ANDROID_DEBUG_KEYSTORE_BASE64` | Obrigatório no CI: keystore original da versão 0.1.3, com o SHA-1 fixado. |

Não configurar Client Secret, senhas das contas ou tokens Spotify. O app usa PKCE e mantém a sessão no dispositivo.

## Organização

- `core/`: modelos das duas contas, PKCE, parser LRC e relógio/timeline, com testes JVM.
- `app/.../data/`: autenticação, sessão, Web API, SDK e provedores de letras.
- `app/.../ui/`: Compose, Navigation 3, temas e ViewModel.
- `app/src/main/assets/memories/`: 60 cartões originais.
- `docs/plan.md`: fluxo, requisitos e sequência de entregas.

Dependências são fixadas em `gradle/libs.versions.toml`. O SDK oficial está em `app/libs`, com checksum e atribuição em `docs/third-party.md`. A primeira versão usa um container explícito de dependências e SharedPreferences para configurações pequenas; Room e o backend entram quando forem necessários aos dados compartilhados.

## Próximas entregas

- Dedicações sincronizadas entre os dois celulares.
- Preferências musicais e recomendações personalizadas.
- Seleção persistente de playlists do casal e link do Match/Blend.
- Detalhes/edição de playlists e seleção de trechos.
- Novos provedores, suporte TTML/tempos por palavra e busca manual de correspondência.
- Mais validação em tablet, dobrável, fonte ampliada e aparelho real com as duas contas.

## Créditos

Ilustração e cartões: projeto original de [marizitoss](https://github.com/marizitoss/pudinzinho), mantidos como parte do presente do casal. Pixelify Sans: licença OFL incluída em `docs/licenses`. SDK Spotify: licença incluída no mesmo diretório.

A preparação para merge e os critérios de validação estão em [docs/integration.md](docs/integration.md).
