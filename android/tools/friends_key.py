"""Makes the key that signs the builds for testers, from one long password: KEEPSKY_TEST_KEY.

The same password always makes the same key, so nothing but the password has to be kept, and there is no key file that
could get lost or end up somewhere. Android lets an update replace an app only when both are signed with one key. This
key is for test builds alone. What goes to Google Play has its own (see RELEASE.md).

    python3 tools/friends_key.py OUT.p12 PASSWORD_FILE
"""
import datetime
import hashlib
import os
import secrets
import sys

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import pkcs12

ORDER = 0xFFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551  # of the curve P-256


def make(words: str):
    words = words.strip()
    if len(words) < 24:
        sys.exit("KEEPSKY_TEST_KEY is too short. Use at least 24 characters that nobody could guess.")
    raw = hashlib.scrypt(words.encode(), salt=b"keepsky test builds, key 1", n=2**17, r=8, p=1, maxmem=2**28, dklen=48)
    key = ec.derive_private_key(int.from_bytes(raw, "big") % (ORDER - 1) + 1, ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "Keepsky test builds")])
    # Every part of the certificate is fixed and so is its signature: Android compares it byte for byte.
    paper = (
        x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key()).serial_number(1)
        .not_valid_before(datetime.datetime(2026, 1, 1)).not_valid_after(datetime.datetime(2076, 1, 1))
        .sign(key, hashes.SHA256(), ecdsa_deterministic=True)
    )
    return key, paper


if __name__ == "__main__":
    key, paper = make(os.environ.get("KEEPSKY_TEST_KEY", ""))
    lock = secrets.token_urlsafe(24)
    for path, what in ((sys.argv[2], lock.encode()), (sys.argv[1], pkcs12.serialize_key_and_certificates(b"keepsky", key, paper, None, serialization.BestAvailableEncryption(lock.encode())))):
        with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "wb") as f:
            f.write(what)
    print("Certificate", paper.fingerprint(hashes.SHA256()).hex())
