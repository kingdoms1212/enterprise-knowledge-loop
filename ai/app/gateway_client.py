# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
"""Client for the LLM verification gateway (llm/gateway).

Only the configured gateway address is called. TLS is verified against the given CA file, redirects are not followed
(http.client never follows them), every request is signed and every 200 response must carry a valid response
signature. Request bodies and answers are never logged.
"""
import http.client
import json
import ssl
import time
import uuid
from urllib.parse import urlsplit

from . import signing


class ModelError(Exception):
    """The model or gateway failed. Reported as MODEL_ERROR, never as 'no evidence'."""


class ModelTimeout(ModelError):
    pass


class ModelBusy(ModelError):
    pass


class GatewayClient:
    def __init__(self, url: str, ca_file: str, key: str, *, timeout: float = 60.0):
        parts = urlsplit(url)
        if parts.scheme != "https" or not parts.hostname or parts.path not in ("", "/") or parts.query:
            raise ValueError("gateway url must be https://host:port")
        self.host, self.port = parts.hostname, parts.port or 443
        self.key_id, self.secret = signing.parse_key(key)
        self.context = ssl.create_default_context(cafile=ca_file)
        self.context.minimum_version = ssl.TLSVersion.TLSv1_2
        self.timeout = timeout

    def post(self, path: str, payload: dict, *, timeout: float | None = None) -> dict:
        body = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode()
        nonce = str(uuid.uuid4())
        headers = {
            "content-type": "application/json", "content-length": str(len(body)),
            signing.KEY_ID: self.key_id, signing.TIMESTAMP: str(int(time.time())), signing.NONCE: nonce,
        }
        headers[signing.SIGNATURE] = signing.request_signature(
            self.secret, "POST", path, body, headers[signing.TIMESTAMP], nonce, payload.get("model", ""))
        connection = http.client.HTTPSConnection(self.host, self.port, context=self.context,
                                                 timeout=timeout or self.timeout)
        try:
            connection.request("POST", path, body=body, headers=headers)
            response = connection.getresponse()
            content = response.read(8_000_000)
            supplied = response.getheader(signing.RESPONSE_SIGNATURE, "")
            status = response.status
        except TimeoutError as error:
            raise ModelTimeout("gateway timeout") from error
        except (OSError, http.client.HTTPException) as error:
            raise ModelError("gateway unreachable") from error
        finally:
            connection.close()
        if status == 504:
            raise ModelTimeout("upstream timeout")
        if status == 503:
            raise ModelBusy("gateway busy")
        if status != 200:
            raise ModelError(f"gateway status {status}")
        if not signing.matches(signing.response_signature(self.secret, nonce, status, content), supplied):
            raise ModelError("response signature mismatch")
        try:
            return json.loads(content)
        except ValueError as error:
            raise ModelError("invalid gateway response") from error
