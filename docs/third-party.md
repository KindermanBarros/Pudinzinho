# Componentes e atribuições

## Presente original

Origem: https://github.com/marizitoss/pudinzinho

A ilustração `amorzinho.png`, os 60 cartões `musga_*.jpeg` e a fonte foram trazidos do app criado pela Pessoa B. Os cartões são preservados como imagens originais, sem extração automática ou atribuição inventada de faixas.

## Pixelify Sans

Arquivos regular e bold do projeto original. Licença OFL: `licenses/Pixelify-OFL.txt`.

## Spotify App Remote 0.8.0

SDK oficial: https://github.com/spotify/android-sdk

AAR original: https://raw.githubusercontent.com/spotify/android-sdk/master/app-remote-lib/spotify-app-remote-release-0.8.0.aar

SHA-256: `b5a6dd880eaf01f63a871cba9ef7af77c341f8a94ffc8fdf2e9021f9a9d4c198`.

O binário está incluído para builds reproduzíveis; não é uma implementação simulada. Licença: `licenses/Spotify-SDK-LICENSE.txt`.

## Letras

LRCLIB: https://lrclib.net/docs — consulta por assinatura da gravação.

lyrics.ovh: https://github.com/NTag/lyrics.ovh — alternativa de texto simples.

A interface mostra o provedor que retornou a letra. Conteúdo de letras não faz parte do repositório; apenas as imagens do presente original estão incluídas.

## Síntese Neural On-Device (EdgeTTS GGML/GGUF)

- **CrispASR** (`romara-labs/CrispASR`, licença MIT): base C++ para inferência Kokoro-82M, Orpheus-3B e decodificador SNAC 24 kHz compilada em `libedgetts.so`.
- **ggml** (`ggml-org/ggml`, licença MIT): runtime de tensores e quantização compartilhado.
- **Kokoro-82M** (Apache-2.0), **Orpheus-3B** (Llama 3.2 Community License) e **SNAC 24 kHz** (MIT): pesos GGUF baixados sob demanda pelo usuário em `filesDir/tts/` com verificação SHA-256 (excluídos do Git e do APK).
