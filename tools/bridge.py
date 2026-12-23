#!/usr/bin/env python3
"""Claude's end of the bridge: turns commands into encrypted messages and opens the replies.

  bridge.py seal  SESSION_CODE N COMMAND [JSON_ARGS]   -> SQL that queues the command
  bridge.py open  SESSION_CODE < reply bodies          -> decrypted replies, one per line
"""
import base64, hashlib, hmac, json, os, re, sys, uuid
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

enc = lambda b: base64.urlsafe_b64encode(b).rstrip(b"=").decode()
dec = lambda s: base64.urlsafe_b64decode(s + "=" * (-len(s) % 4))


def parse(code):
    tag, sid, secret = code.strip().split(":")
    secret = dec(secret)
    if tag != "wearhub-session" or len(secret) != 32:
        raise SystemExit("That isn't a session code")
    return str(uuid.UUID(sid)), secret


def key(sid, secret, label):
    return hmac.new(secret, f"wearhub-bridge-v1|{label}|{sid}".encode(), hashlib.sha256).digest()


def seal(sid, secret, label, text, nonce=None):
    nonce = nonce or os.urandom(12)
    return enc(nonce + AESGCM(key(sid, secret, label)).encrypt(nonce, text.encode(), f"{sid}|{label}".encode()))


def open_(sid, secret, label, body):
    raw = dec(body)
    return AESGCM(key(sid, secret, label)).decrypt(raw[:12], raw[12:], f"{sid}|{label}".encode()).decode()


if __name__ == "__main__":
    if len(sys.argv) < 3 or sys.argv[1] not in ("seal", "open"):
        raise SystemExit(__doc__)
    sid, secret = parse(sys.argv[2])
    if sys.argv[1] == "seal":
        n, cmd = int(sys.argv[3]), sys.argv[4]
        args = json.loads(sys.argv[5]) if len(sys.argv) > 5 else {}
        body = seal(sid, secret, "to-phone", json.dumps({"n": n, "cmd": cmd, "args": args}, separators=(",", ":")))
        print(f"insert into bridge.messages (session_id, to_phone, body) values ('{sid}', true, '{body}');")
    else:
        for body in re.findall(r"[A-Za-z0-9_-]{40,}", sys.stdin.read()):
            print(open_(sid, secret, "from-phone", body))
