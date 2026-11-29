#!/usr/bin/env bash
set -euo pipefail
umask 077

cd "$(dirname "$0")/.."
mkdir -p .local
if [ -e .local/debug.keystore ]; then
  echo 'A chave .local/debug.keystore já existe; ela será reutilizada.'
else
  keytool -genkeypair -keystore .local/debug.keystore \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname 'CN=Android Debug,O=Android,C=US'
fi
base64 < .local/debug.keystore | tr -d '\n' > .local/debug.keystore.base64
keytool -list -v -keystore .local/debug.keystore -alias androiddebugkey -storepass android
echo 'Cole o conteúdo de .local/debug.keystore.base64 no secret ANDROID_DEBUG_KEYSTORE_BASE64.'
echo 'Não adicione os arquivos .local ao Git. Esta assinatura é somente para APKs debug.'
