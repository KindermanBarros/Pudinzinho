#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
keystore_path="${1:-.local/debug.keystore}"
if [ ! -f "$keystore_path" ]; then
  echo 'Informe o caminho do keystore PERMANENTE do Pudinzinho. Nenhuma nova chave será gerada.' >&2
  exit 1
fi
python3 scripts/fixed-signing.py export "$keystore_path"
