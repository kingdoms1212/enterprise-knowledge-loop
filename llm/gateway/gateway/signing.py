# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
"""Request signing shared by the gateway and its callers (LLM security strategy 4.3).

canonical = METHOD \\n PATH \\n sha256_hex(body) \\n timestamp \\n nonce \\n model
signature = base64(HMAC-SHA256(secret[key_id], canonical))

The response carries base64(HMAC-SHA256(secret, "response" \\n nonce \\n status \\n sha256_hex(body))) so the
caller can tell that the answer came from the gateway and was not altered on the way back.
"""
import base64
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


def request_signature(secret: bytes, method: str, path: str, body: bytes, timestamp: str, nonce: str, model: str) -> str:
    return _mac(secret, "\n".join([method.upper(), path, body_hash(body), timestamp, nonce, model]))


def response_signature(secret: bytes, nonce: str, status: int, body: bytes) -> str:
    return _mac(secret, "\n".join(["response", nonce, str(status), body_hash(body)]))


def signed_headers(key_id: str, secret: bytes, method: str, path: str, body: bytes, timestamp: str, nonce: str,
                   model: str) -> dict[str, str]:
    return {KEY_ID: key_id, TIMESTAMP: timestamp, NONCE: nonce,
            SIGNATURE: request_signature(secret, method, path, body, timestamp, nonce, model)}


def matches(expected: str, supplied: str) -> bool:
    return hmac.compare_digest(expected.encode(), supplied.encode())
