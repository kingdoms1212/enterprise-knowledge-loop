# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
"""smoke: GPU 적재 여부와 생성·임베딩 지연을 잰다. `llm.sh up` 뒤 WSL에서 실행한다.

결과(첫 토큰까지 걸린 시간, 초당 토큰, GPU 적재 비율)는 장비·양자화·context와 함께 기록한다.
"""
import json
import subprocess
import time

from verify_offline import EMBEDDING, GENERATION, call


def main() -> None:
    question = "사내 문서 검색 시스템에서 권한 검사를 세 번 하는 이유를 두 문장으로 설명하라."
    for label in ("cold", "warm"):
        started = time.monotonic()
        status, body, _, _ = call("POST", "/api/chat", {
            "model": GENERATION, "stream": False, "think": False,
            "messages": [{"role": "user", "content": question}], "options": {"num_predict": 256, "num_ctx": 8192}})
        elapsed = time.monotonic() - started
        data = json.loads(body)
        tokens, eval_ns = data.get("eval_count", 0), data.get("eval_duration", 1)
        print(f"[{label}] status={status} total={elapsed:.1f}s load={data.get('load_duration', 0) / 1e9:.1f}s "
              f"prompt_tokens={data.get('prompt_eval_count')} output_tokens={tokens} "
              f"tokens_per_s={tokens / (eval_ns / 1e9):.1f}")
    print("answer:", data["message"]["content"][:300].replace("\n", " "))
    started = time.monotonic()
    status, body, _, _ = call("POST", "/api/embed", {"model": EMBEDDING, "input": ["문장 하나"] * 32})
    print(f"[embed x32] status={status} total={time.monotonic() - started:.2f}s")
    print(subprocess.run(["docker", "exec", "ekl-llm-ollama-1", "ollama", "ps"], capture_output=True, text=True).stdout)


if __name__ == "__main__":
    main()
