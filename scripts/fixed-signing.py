#!/usr/bin/env python3
"""Restore the existing signing identity; never generate a replacement key."""
import argparse
import base64
import binascii
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent
PIN_FILE = ROOT / "config/debug-signing.sha1"


class SigningError(RuntimeError):
    pass


def normalize(value):
    result = value.strip().replace(":", "").upper()
    if not re.fullmatch(r"[0-9A-F]{40}", result):
        raise SigningError("Fingerprint SHA-1 inválido.")
    return result


def expected():
    return normalize(PIN_FILE.read_text())


def keystore_fingerprint(path):
    result = subprocess.run([
        "keytool", "-exportcert", "-keystore", str(path),
        "-alias", "androiddebugkey", "-storepass", "android",
    ], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode != 0 or not result.stdout:
        raise SigningError("Keystore inválido: confira o alias androiddebugkey e a senha debug.")
    return hashlib.sha1(result.stdout).hexdigest().upper()


def verify_keystore(path):
    if keystore_fingerprint(path) != expected():
        raise SigningError("A chave não corresponde ao SHA-1 permanente do Pudinzinho. Nenhuma nova assinatura será usada.")


def restore(secret, temp_dir, environment_file):
    if not secret.strip():
        raise SigningError("ANDROID_DEBUG_KEYSTORE_BASE64 ausente. É obrigatória a chave permanente do Pudinzinho; o CI não criará outra.")
    try:
        data = base64.b64decode("".join(secret.split()), validate=True)
    except (ValueError, binascii.Error):
        raise SigningError("ANDROID_DEBUG_KEYSTORE_BASE64 não contém base64 válido.") from None
    descriptor, name = tempfile.mkstemp(prefix="pudinzinho-signing-", suffix=".keystore", dir=temp_dir)
    path = Path(name)
    try:
        with os.fdopen(descriptor, "wb") as output:
            output.write(data)
        verify_keystore(path)
        with Path(environment_file).open("a") as output:
            output.write(f"PUDINZINHO_DEBUG_KEYSTORE={path}\n")
    except BaseException:
        path.unlink(missing_ok=True)
        raise
    print("Assinatura permanente do Pudinzinho validada.")
    return path


def verify_apk(apk):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        raise SigningError("Android SDK não configurado para verificar o APK.")
    signer = Path(sdk) / "build-tools/35.0.0/apksigner"
    result = subprocess.run([str(signer), "verify", "--print-certs", str(apk)],
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if result.returncode != 0:
        raise SigningError("A verificação criptográfica da assinatura do APK falhou.")
    fingerprints = re.findall(r"Signer #\d+ certificate SHA-1 digest:\s*([0-9a-fA-F]+)", result.stdout)
    if len(fingerprints) != 1 or normalize(fingerprints[0]) != expected():
        raise SigningError("O APK não usa exclusivamente a assinatura fixa permanente do Pudinzinho. Publicação bloqueada.")
    print("APK validado com o SHA-1 permanente do Pudinzinho.")


def export_original(source):
    verify_keystore(source)
    folder = ROOT / ".local"
    folder.mkdir(exist_ok=True)
    target = folder / "debug.keystore.base64"
    descriptor = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    os.chmod(target, 0o600)
    with os.fdopen(descriptor, "w") as output:
        output.write(base64.b64encode(Path(source).read_bytes()).decode())
    print("Chave original validada. Use .local/debug.keystore.base64 no secret ANDROID_DEBUG_KEYSTORE_BASE64.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["restore", "verify-apk", "export"])
    parser.add_argument("path", nargs="?")
    args = parser.parse_args()
    try:
        if args.action == "restore":
            restore(os.environ.get("ANDROID_DEBUG_KEYSTORE_BASE64", ""),
                    os.environ["RUNNER_TEMP"], os.environ["GITHUB_ENV"])
        elif args.action == "verify-apk" and args.path:
            verify_apk(args.path)
        elif args.action == "export" and args.path:
            export_original(args.path)
        else:
            parser.error("Informe o caminho do APK ou do keystore original.")
    except (SigningError, OSError, KeyError) as error:
        print(f"::error::{error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
