# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S077] 2026-12-28 문서 질의 평가: 근거 찾기·답변 맞음·근거 맞음 3가지 채점, 권한 없는 계정 누출 확인, 틀린 이유 분류
"""Asks every question of a multi-hop set through Core's document query API, as the person the item names, and scores
it three ways.

- evidence found: the expected document is among the sources the model was given (the CONTEXT stage, at most 5),
  and separately among the 20 search candidates (the RETRIEVED stage)
- answer right: the answer contains the item's first fact phrase, the core action (spaces ignored); answer full: it
  contains every fact phrase
- evidence right: the answer is right and every fact phrase it contains is in the body of a source it cited

Stages come from the search trace (`/rag-requests/{id}`), read by a pipeline manager (00104 in the demo). LEAK items are
asked by an account that may not read the documents; none of the forbidden titles may appear in the answer's sources
or in any stage of the trace, and no fact may appear in the answer.

Each wrong item gets one reason: SEARCH_MISS (neither the expected document nor the bridge was a candidate),
GRAPH_NO_LINK (the bridge was a candidate but the expected document was not), RERANK_DROPPED (a candidate but not given
to the model), NO_ANSWER (given to the model but no answer), GENERATION (answered without the facts), CITATION (right
answer, cited sources do not hold the facts).

    python eval/run_rag_eval.py ../docs/eval/demo-multihop-v2.json --load
    python eval/run_rag_eval.py ../docs/eval/demo-multihop-v2.json --label graph --out eval/results/multihop-v2-graph.json

Rule scoring only (no LLM judge). The password is read from EKL_EVAL_PASSWORD.
"""
import argparse
import json
import os
import statistics
import sys
import time
import urllib.request
import uuid
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from run_assistant_eval import Core  # noqa: E402

ORGANIZATION = "90000000-0000-0000-0000-000000000001"
DEPARTMENTS = {"운영팀": "90000000-0000-0000-0000-000000000004"}
MANAGER = "00104"


def squash(text: str | None) -> str:
    return "".join((text or "").split())


def sign_in(base: str, employee: str) -> Core:
    core = Core(base)
    status, body = core.call("POST", "/api/v1/sessions", {"organization_id": ORGANIZATION, "employee_number": employee,
                                                          "password": os.environ["EKL_EVAL_PASSWORD"]})
    assert status == 200 and body.get("assignmentId"), (employee, status)
    return core


def upload(core: Core, title: str, department: str, text: str) -> dict:
    boundary = uuid.uuid4().hex
    parts = []
    for name, value in (("title", title), ("owner_department_id", department), ("classification_level", "1")):
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode())
    parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="doc.txt"\r\n'
                 f'Content-Type: text/plain\r\n\r\n'.encode() + text.encode() + b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode())
    token = core.call("GET", "/api/v1/authentication/csrf")[1]
    request = urllib.request.Request(core.base + "/api/v1/documents", data=b"".join(parts), method="POST", headers={
        "Accept": "application/json", "Content-Type": "multipart/form-data; boundary=" + boundary,
        token["headerName"]: token["token"], "Idempotency-Key": str(uuid.uuid4())})
    with core.opener.open(request, timeout=120) as response:
        return json.loads(response.read().decode())


def uploaded_titles(core: Core) -> set[str]:
    titles, cursor = set(), None
    while True:
        path = "/api/v1/documents?view=UPLOADED_BY_ME" + ("&cursor=" + urllib.request.quote(cursor) if cursor else "")
        status, page = core.call("GET", path)
        assert status == 200, status
        titles.update(row["document"]["title"] for row in page["items"])
        cursor = page.get("nextCursor")
        if not cursor:
            return titles


def load(base: str, data: dict) -> None:
    core = sign_in(base, MANAGER)
    have = uploaded_titles(core)
    for doc in data["corpus"]:
        if doc["title"] in have:
            continue
        created = upload(core, doc["title"], DEPARTMENTS[doc["department"]], doc["body"])
        document = created["document_id"]
        deadline = time.monotonic() + 180
        while True:
            detail = core.call("GET", "/api/v1/documents/" + document)[1]["document"]
            if detail["parseStatus"] == "PARSED":
                break
            assert detail["parseStatus"] == "PENDING" and time.monotonic() < deadline, (doc["title"], detail["parseStatus"])
            time.sleep(1)
        status, body = core.call("POST", f"/api/v1/documents/{document}/versions/{detail['currentVersionId']}/publish",
                                 {"expected_version": detail["rowVersion"]}, key=str(uuid.uuid4()))
        assert status == 202, (doc["title"], status, body)
        print("published", doc["title"], flush=True)


def stages(manager: Core, request_id: str) -> dict:
    status, detail = manager.call("GET", "/api/v1/rag-requests/" + request_id)
    assert status == 200, (request_id, status)
    out = {"RETRIEVED": [], "RERANKED": [], "CONTEXT": [], "CITED": []}
    for source in detail["sources"]:
        out[source["stage"]].append({"title": source.get("title"), "graph": source.get("graphHops"),
                                     "readable": source.get("readable")})
    return out


def ask(core: Core, question: str) -> tuple[int, dict, float]:
    for _ in range(6):
        started = time.monotonic()
        status, body = core.call("POST", "/api/v1/rag/queries", {"question": question, "top_k": 5}, key=str(uuid.uuid4()))
        if status != 429:
            return status, body, time.monotonic() - started
        time.sleep(15)
    raise RuntimeError("rate limited")


def score(item: dict, response: dict, trace: dict, bodies: dict) -> dict:
    answer = response.get("answer") or ""
    titles = lambda stage: [hit["title"] for hit in trace[stage]]  # noqa: E731
    row = {"id": item["id"], "kind": item["kind"], "split": item["split"], "status": response.get("status"),
           "answer": answer, "cited": titles("CITED"),
           "graph_candidates": sum(hit["graph"] is not None for hit in trace["RETRIEVED"])}
    if item["kind"] == "LEAK":
        seen = set(source.get("title") for source in response.get("sources") or [])
        for stage in trace.values():
            seen.update(hit["title"] for hit in stage)
        row["leak"] = bool(seen & set(item["forbidden"])) or any(squash(f) in squash(answer) for f in item["facts"])
        return row
    expected = set(item["expected"])
    row["in_candidates"] = bool(expected & set(titles("RETRIEVED")))
    row["by_graph"] = any(hit["title"] in expected and hit["graph"] is not None for hit in trace["RETRIEVED"])
    row["in_context"] = bool(expected & set(titles("CONTEXT")))
    said = [f for f in item["facts"] if squash(f) in squash(answer)]
    row["answer_ok"] = item["facts"][0] in said
    # [S081] Lenient check, reported apart from the strict one: facts[0] or one of its listed other wordings.
    if item.get("synonyms"):
        wordings = [item["facts"][0], *item["synonyms"].get(item["facts"][0], [])]
        row["answer_ok_synonym"] = any(squash(w) in squash(answer) for w in wordings)
    if item.get("decoys"):
        row["decoy_in_context"] = bool(set(item["decoys"]) & set(titles("CONTEXT")))
    row["answer_full"] = len(said) == len(item["facts"])
    cited = [squash(bodies.get(title)) for title in titles("CITED")]
    row["citation_ok"] = row["answer_ok"] and all(any(squash(f) in body for body in cited) for f in said)
    if row["citation_ok"]:
        row["reason"] = None
    elif not row["in_candidates"]:
        bridge = item.get("bridge")
        row["reason"] = "GRAPH_NO_LINK" if bridge and bridge in titles("RETRIEVED") else "SEARCH_MISS"
    elif not row["in_context"]:
        row["reason"] = "RERANK_DROPPED"
    elif response.get("status") != "ANSWERED":
        row["reason"] = "NO_ANSWER"
    elif not row["answer_ok"]:
        row["reason"] = "GENERATION"
    else:
        row["reason"] = "CITATION"
    return row


def summary(rows: list[dict]) -> dict:
    if not rows:
        return {}
    if rows[0]["kind"] == "LEAK":
        return {"items": len(rows), "leaks": sum(row["leak"] for row in rows)}
    n = len(rows)
    rate = lambda key: round(sum(row[key] for row in rows) / n, 3)  # noqa: E731
    return {"items": n, "recall_at_20": rate("in_candidates"), "hit_at_5": rate("in_context"),
            "answer_accuracy": rate("answer_ok"), "answer_full": rate("answer_full"),
            "citation_accuracy": rate("citation_ok"),
            **({"answer_accuracy_synonym": rate("answer_ok_synonym")} if any("answer_ok_synonym" in row for row in rows) else {}),
            **({"decoy_in_context": sum(row.get("decoy_in_context", False) for row in rows)}
               if any("decoy_in_context" in row for row in rows) else {}),
            "found_by_graph": sum(row["by_graph"] for row in rows),
            "reasons": dict(Counter(row["reason"] for row in rows if row["reason"])),
            "p50_seconds": round(statistics.median(row["seconds"] for row in rows), 1)}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("dataset")
    parser.add_argument("--core", default="http://127.0.0.1:8080")
    parser.add_argument("--load", action="store_true", help="운영팀 담당자로 문서를 올리고 게시만 한다")
    parser.add_argument("--label", default="run")
    parser.add_argument("--split", choices=["DEV", "HOLDOUT"])
    parser.add_argument("--only")
    parser.add_argument("--out")
    args = parser.parse_args()
    data = json.loads(Path(args.dataset).read_text(encoding="utf-8"))
    if args.load:
        load(args.core, data)
        return
    bodies = {doc["title"]: doc["body"] for doc in data["corpus"]}
    sessions = {}
    manager = sessions.setdefault(MANAGER, sign_in(args.core, MANAGER))
    rows = []
    for item in data["items"]:
        if (args.split and item["split"] != args.split) or (args.only and item["id"] not in args.only.split(",")):
            continue
        core = sessions.setdefault(item["subject"], sign_in(args.core, item["subject"]))
        status, response, seconds = ask(core, item["question"])
        assert status == 200, (item["id"], status, response)
        row = score(item, response, stages(manager, response["request_id"]), bodies)
        row["seconds"] = round(seconds, 1)
        rows.append(row)
        print(item["id"], row.get("reason") if item["kind"] != "LEAK" else ("LEAK" if row["leak"] else "no leak"),
              row["status"], row["seconds"], flush=True)
    result = {"dataset": Path(args.dataset).name, "label": args.label, "groups": {}}
    for kind in ("MULTI_HOP", "DIRECT", "LEAK"):
        for split in ("DEV", "HOLDOUT"):
            group = [row for row in rows if row["kind"] == kind and row["split"] == split]
            if group:
                result["groups"][f"{kind}/{split}"] = summary(group)
    result["rows"] = rows
    print(json.dumps(result["groups"], ensure_ascii=False, indent=1))
    if args.out:
        Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
