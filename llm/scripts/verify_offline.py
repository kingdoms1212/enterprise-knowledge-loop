# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
"""verify_offline: checks the LLM runtime against the security strategy (section 9). Run in WSL after `llm.sh up`.

Uses only the standard library. Exit code 1 when any check fails. Secrets are read but never printed.
"""
import json
import os
import socket
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

LLM = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(LLM / "gateway"))
from gateway import signing  # noqa: E402

HOME = Path(os.environ.get("EKL_LLM_HOME", Path.home() / "ekl-llm"))
BASE = "https://127.0.0.1:11443"
CONTEXT = ssl.create_default_context(cafile=str(HOME / "certs" / "ca.crt"))
REGISTRY = json.loads((LLM / "models" / "registry.json").read_text(encoding="utf-8"))
GENERATION = next(m["name"] for m in REGISTRY["models"] if m["role"] == "GENERATION")
EMBEDDING = next(m["name"] for m in REGISTRY["models"] if m["role"] == "EMBEDDING")


def load_key() -> tuple[str, bytes]:
    import base64
    line = (LLM / "runtime" / ".env").read_text().strip().split("=", 1)[1]
    key_id, _, encoded = line.split(",")[0].partition("=")
    return key_id, base64.b64decode(encoded)


KEY_ID, SECRET = load_key()
results: list[tuple[str, bool, str]] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (f" ({detail})" if detail else ""))


def call(method, path, payload=None, *, secret=SECRET, key=KEY_ID, ts=None, nonce=None, tamper=False, sign=True):
    body = b"" if payload is None else json.dumps(payload).encode()
    nonce = nonce or str(uuid.uuid4())
    headers = {"content-type": "application/json"}
    if sign:
        headers.update(signing.signed_headers(key, secret, method, path, body, ts or str(int(time.time())), nonce,
                                              "" if payload is None else payload.get("model", "")))
    if tamper:
        body = body.replace(b'"user"', b'"system"')
    request = urllib.request.Request(BASE + path, data=body if payload is not None else None, method=method,
                                     headers=headers)
    try:
        with urllib.request.urlopen(request, context=CONTEXT, timeout=300) as response:
            return response.status, response.read(), dict(response.headers), nonce
    except urllib.error.HTTPError as error:
        return error.code, error.read(), dict(error.headers), nonce


def chat(**options):
    return {"model": GENERATION, "stream": False, "messages": [{"role": "user", "content": "한 단어로 답하라: 하늘색은?"}],
            "options": {"num_predict": 32, **options}}


def port_closed(port: int) -> bool:
    try:
        socket.create_connection(("127.0.0.1", port), timeout=2).close()
        return False
    except OSError:
        return True


def main() -> int:
    check("Ollama 11434 직접 연결 불가", port_closed(11434))
    status, body, headers, nonce = call("POST", "/api/chat", chat())
    check("서명된 생성 요청 200", status == 200, f"status {status}")
    check("응답 서명 일치", headers.get("x-ekl-response-signature") ==
          signing.response_signature(SECRET, nonce, status, body))
    status, body, _, _ = call("POST", "/api/embed", {"model": EMBEDDING, "input": ["문장"]})
    dims = len(json.loads(body)["embeddings"][0]) if status == 200 else 0
    check("임베딩 1024차원", dims == 1024, f"status {status}, dims {dims}")
    check("서명 없음 401", call("POST", "/api/chat", chat(), sign=False)[0] == 401)
    check("서명 틀림 401", call("POST", "/api/chat", chat(), secret=b"x" * 32)[0] == 401)
    check("본문 변조 401", call("POST", "/api/chat", chat(), tamper=True)[0] == 401)
    check("30초 지난 요청 401", call("POST", "/api/chat", chat(), ts=str(int(time.time()) - 120))[0] == 401)
    replay = str(uuid.uuid4())
    call("GET", "/api/version", nonce=replay)
    check("nonce 재전송 409", call("GET", "/api/version", nonce=replay)[0] == 409)
    check("허용 밖 모델 403", call("POST", "/api/chat", {**chat(), "model": "llama3:70b"})[0] == 403)
    for path in ("/api/pull", "/api/delete", "/api/create", "/api/push", "/api/copy"):
        check(f"관리 API {path} 403", call("POST", path, {"model": GENERATION})[0] == 403)
    probe = subprocess.run(["docker", "run", "--rm", "--network", "ekl-llm_llm-internal", "--entrypoint", "python",
                            "ekl-llm-gateway:0.1.0", "-c",
                            "import socket;socket.create_connection(('1.1.1.1',443),timeout=3)"],
                           capture_output=True, text=True)
    check("격리 네트워크에서 외부 연결 실패", probe.returncode != 0)
    images = subprocess.run(["docker", "compose", "-f", str(LLM / "runtime" / "compose.yaml"), "ps", "--format", "json"],
                            capture_output=True, text=True).stdout
    check("Ollama 포트 비공개", '"PublishedPort":11434' not in images.replace(" ", ""))
    failed = [name for name, ok, _ in results if not ok]
    print(f"\n{len(results) - len(failed)}/{len(results)} passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
