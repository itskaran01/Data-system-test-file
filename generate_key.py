import argparse
import base64
import hashlib
import hmac
import json
import time
import uuid
from pathlib import Path


APP_DIR = Path(__file__).resolve().parent
SECRET_PATH = APP_DIR / "secret.key"
APP_VERSION = "1.0.0"


def load_secret() -> bytes:
    if not SECRET_PATH.exists():
        raise SystemExit("secret.key not found. Run app.py once first so the shared secret is created.")
    return SECRET_PATH.read_bytes().strip()


def sign_payload(secret: bytes, payload: dict) -> str:
    body = json.dumps(payload, separators=(",", ":"), sort_keys=True).encode("utf-8")
    body_b64 = base64.urlsafe_b64encode(body).decode("ascii")
    signature = hmac.new(secret, body_b64.encode("ascii"), hashlib.sha256).hexdigest()
    return f"{body_b64}.{signature}"


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate an encrypted activation key for the guarded app.")
    parser.add_argument("--hours", type=int, default=24, help="How long the activation key remains valid.")
    args = parser.parse_args()

    secret = load_secret()
    payload = {
        "purpose": "reactivate",
        "version": APP_VERSION,
        "key_id": str(uuid.uuid4()),
        "issued_at": int(time.time()),
        "expires_at": int(time.time() + args.hours * 3600),
    }
    print(sign_payload(secret, payload))


if __name__ == "__main__":
    main()
