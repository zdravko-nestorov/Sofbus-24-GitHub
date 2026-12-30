"""Make a backup file in the old format of the app: a ZIP with AES-256 encryption, written as Base64 text.

Python has no AES, so the key stream comes from the openssl command. It is a part of macOS.
"""
import base64
import hashlib
import hmac
import os
import re
import shutil
import struct
import subprocess
import zlib
from pathlib import Path

from device import Skip


def read_password(app_repo):
    """Read the password from the app code. Never print it and never write it to a file."""
    for source in Path(app_repo).glob("sofbus24/src/main/java/**/BackupData.java"):
        found = re.search(r'BACKUP_PASSWORD\s*=\s*"([^"]+)"', source.read_text(encoding="utf-8"))
        if found:
            return found.group(1).encode()
    raise Skip("--app-repo has no BackupData.java with the password of the backup")


def encrypt(data, password):
    """The AES format of WinZip (AE-2): salt, password check, data, signature."""
    salt = os.urandom(16)
    keys = hashlib.pbkdf2_hmac("sha1", password, salt, 1000, 66)
    counters = b"".join(number.to_bytes(16, "little") for number in range(1, len(data) // 16 + 2))
    stream = subprocess.run(["openssl", "enc", "-aes-256-ecb", "-nopad", "-K", keys[:32].hex()],
                            input=counters, capture_output=True, check=True).stdout
    secret = bytes(a ^ b for a, b in zip(data, stream))
    return salt + keys[64:] + secret + hmac.new(keys[32:64], secret, "sha1").digest()[:10]


def make(files, app_repo):
    """files: path in the ZIP -> bytes. Return the bytes of the backup file."""
    if not app_repo:
        raise Skip("it needs --app-repo, to read the password of the backup from the app code")
    if not shutil.which("openssl"):
        raise Skip("the openssl command is not found")
    password = read_password(app_repo)
    body = directory = b""
    for path, data in files.items():
        packer = zlib.compressobj(wbits=-15)
        secret = encrypt(packer.compress(data) + packer.flush(), password)
        name = path.encode()
        # Flag 1 = encrypted, method 99 = AES. The extra field says: AE-2, AES-256, real method 8 (deflate)
        common = struct.pack("<HHHHHIIIHH", 51, 1, 99, 0, 0x5C21, 0, len(secret), len(data), len(name), 11)
        extra = struct.pack("<HHH2sBH", 0x9901, 7, 2, b"AE", 3, 8)
        directory += b"PK\x01\x02" + struct.pack("<H", 51) + common + struct.pack("<HHHII", 0, 0, 0, 0, len(body)) + name + extra
        body += b"PK\x03\x04" + common + name + extra + secret
    end = b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, len(files), len(files), len(directory), len(body), 0)
    return base64.encodebytes(body + directory + end)
