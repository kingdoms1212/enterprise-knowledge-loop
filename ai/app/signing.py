# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
"""HMAC request signing (LLM security strategy 4.3).

AI -> gateway:  METHOD \\n PATH \\n sha256_hex(body) \\n timestamp \\n nonce \\n model   (same as llm/gateway)
Core -> AI:     METHOD \\n PATH \\n sha256_hex(body) \\n timestamp \\n nonce

The two hops use different keys. A response carries
base64(HMAC-SHA256(secret, "response" \\n nonce \\n status \\n sha256_hex(body))).
"""
import base64
import binascii
import hashlib
import hmac

KEY_ID = "x-ekl-key-id"
TIMESTAMP = "x-ekl-timestamp"
NONCE = "x-ekl-nonce"
SIGNATURE = "x-ekl-signature"
RESPONSE_SIGNATURE = "x-ekl-response-signature"


def body_hash(body: bytes) -> str:
    return hashlib.sha256(body).hexdigest()


def _mac(secret: bytes, message: str) -> str:
    return base64.b64encode(hmac.new(secret, message.encode(), hashlib.sha256).digest()).decode()


def request_signature(secret: bytes, method: str, path: str, body: bytes, timestamp: str, nonce: str,
                      model: str | None = None) -> str:
    fields = [method.upper(), path, body_hash(body), timestamp, nonce]
    return _mac(secret, "\n".join(fields if model is None else [*fields, model]))


def response_signature(secret: bytes, nonce: str, status: int, body: bytes) -> str:
    return _mac(secret, "\n".join(["response", nonce, str(status), body_hash(body)]))


def matches(expected: str, supplied: str) -> bool:
    return hmac.compare_digest(expected.encode(), supplied.encode())


def parse_key(raw: str) -> tuple[str, bytes]:
    """`key_id=base64secret` with at least 32 bytes of secret."""
    key_id, _, encoded = raw.strip().partition("=")
    try:
        secret = base64.b64decode(encoded, validate=True)
    except (ValueError, binascii.Error):
        raise ValueError("signing key must be key_id=base64") from None
    if not key_id or len(secret) < 32:
        raise ValueError("signing key must be key_id=base64 with at least 32 bytes")
    return key_id, secret


def parse_keys(raw: str) -> dict[str, bytes]:
    """`key_id=base64[,key_id=base64]`. Two entries let a key rotate without downtime."""
    return dict(parse_key(part) for part in raw.split(",") if part.strip())
