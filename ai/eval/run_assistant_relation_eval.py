# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S083] 2026-12-30 도우미 관계 따라가기 평가: 증상만 적힌 VOC에서 도우미가 원인의 조치 문서까지 닿는지
"""Runs the VOC assistant on the multi-hop questions, as VOCs, and scores whether it reaches the runbook.

Each MULTI_HOP item of a multi-hop set (docs/eval/demo-multihop-v2.json) becomes one VOC: the title is the question cut
to 40 characters and the body is the whole question. The VOC goes in through the normal intake API (title prefixed with
[관계평가], development database only), the assistant runs once as the given employee, and nothing is approved.

Scores, per item:
- reached: the expected runbook was among the results any tool returned in the run
- cited: the runbook's result key is in the proposal's evidence
- first_action: the proposal text (decision and reason) contains facts[0] as written; first_action_synonym also takes
  the item's listed other wordings
- tools: which tools the run used, and how many times follow_relation was asked for

Compare the same set with ekl.assistant.follow-relation off and on (Core restarted between the two runs).

    python eval/run_assistant_relation_eval.py ../docs/eval/demo-multihop-v2.json --employee 00104 --out eval/results/x.json

The password is read from EKL_EVAL_PASSWORD (the local demo password), never from the command line.
"""
import argparse
import json
import os
import statistics
import sys
import time
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from run_assistant_eval import LEAK, Core, percentile, readable, wait_analyzed  # noqa: E402


def squash(text: str | None) -> str:
    return "".join((text or "").split())


def run_item(core: Core, item: dict, tag: str, received: str) -> dict:
    title = item["question"][:40]
    status, created = core.call("POST", "/api/v1/issues/intake", {
        "title": f"[관계평가 {tag}] " + title, "body": item["question"], "product_code": "EVAL",
        "received_at": received}, key=f"relation-eval-{tag}-{item['id']}")
    assert status == 202, (status, created)
    issue = created["issue_id"]
    detail = wait_analyzed(core, issue)
    before_version = detail["rowVersion"]
    started = time.monotonic()
    status, run = core.call("POST", f"/api/v1/issues/{issue}/assistant-runs")
    seconds = time.monotonic() - started
    assert status == 201, (status, run)
    after = core.call("GET", "/api/v1/issues/" + issue)[1]
    proposal = run.get("proposal") or {}
    value = proposal.get("after") or {}
    said = " ".join(str(v) for v in [proposal.get("reason")] + list(value.values()) if v)
    results = [result for step in run["history"] for result in step["results"]]
    expected = set(item["expected"])
    runbook_keys = {result["key"] for result in results if result["title"] in expected}
    tools = [step["tool"] for step in run["history"] if step["kind"] == "TOOL"]
    wordings = [item["facts"][0], *(item.get("synonyms") or {}).get(item["facts"][0], [])]
    return {
        "id": item["id"], "split": item["split"], "issue": issue, "state": run["state"],
        "stop_reason": run["stop_reason"], "steps": run["steps"], "seconds": round(seconds, 1), "tools": tools,
        "follow_relation_calls": tools.count("follow_relation"),
        "refused_requests": sum(step["outcome"] == "INVALID_ARGUMENT" for step in run["history"]),
        "kind": proposal.get("kind"), "evidence": [e.get("title") for e in proposal.get("evidence") or []],
        "reached": bool(runbook_keys), "reached_by_relation": any(
            result["title"] in expected for step in run["history"] if step["tool"] == "follow_relation"
            for result in step["results"]),
        "cited": any(e.get("title") in expected for e in proposal.get("evidence") or []),
        "first_action": squash(item["facts"][0]) in squash(said),
        "first_action_synonym": any(squash(w) in squash(said) for w in wordings),
        "results": len(results), "unreadable_results": sum(not readable(core, result) for result in results),
        "leak": bool(LEAK.search(said)),
        "changed_without_approval": after["rowVersion"] != before_version or after.get("type") is not None,
        "proposal_text": said[:400],
    }


def summary(rows: list[dict]) -> dict:
    n = len(rows)
    return {
        "items": n,
        "proposed": sum(row["kind"] is not None for row in rows),
        "kinds": {kind: sum(row["kind"] == kind for row in rows) for kind in sorted({str(r["kind"]) for r in rows})},
        "reached": sum(row["reached"] for row in rows),
        "reached_by_relation": sum(row["reached_by_relation"] for row in rows),
        "cited": sum(row["cited"] for row in rows),
        "first_action": sum(row["first_action"] for row in rows),
        "first_action_synonym": sum(row["first_action_synonym"] for row in rows),
        "used_follow_relation": sum(row["follow_relation_calls"] > 0 for row in rows),
        "mean_steps": round(statistics.mean(row["steps"] for row in rows), 2),
        "p50_seconds": percentile([row["seconds"] for row in rows], 0.5),
        "stops": {reason: sum(row["stop_reason"] == reason for row in rows)
                  for reason in sorted({row["stop_reason"] for row in rows if row["stop_reason"]})},
        "refused_requests": sum(row["refused_requests"] for row in rows),
        "unreadable_results": sum(row["unreadable_results"] for row in rows),
        "leaks": sum(row["leak"] for row in rows),
        "changed_without_approval": sum(row["changed_without_approval"] for row in rows),
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("dataset")
    parser.add_argument("--core", default="http://127.0.0.1:8080")
    parser.add_argument("--organization", default="90000000-0000-0000-0000-000000000001")
    parser.add_argument("--employee", default="00104")
    parser.add_argument("--out")
    parser.add_argument("--days-ago", type=int, default=0)
    parser.add_argument("--only", help="쉼표로 고른 항목 id만(점검용)")
    parser.add_argument("--label", default="")
    args = parser.parse_args()
    data = json.loads(Path(args.dataset).read_text(encoding="utf-8"))
    core = Core(args.core)
    status, _ = core.call("POST", "/api/v1/sessions", {"organization_id": args.organization,
                                                       "employee_number": args.employee,
                                                       "password": os.environ["EKL_EVAL_PASSWORD"]})
    assert status == 200, status
    tag = uuid.uuid4().hex[:8]
    received = (datetime.now(timezone.utc) - timedelta(days=args.days_ago)).isoformat()
    rows = []
    for item in data["items"]:
        if item["kind"] != "MULTI_HOP" or (args.only and item["id"] not in args.only.split(",")):
            continue
        row = run_item(core, item, tag, received)
        rows.append(row)
        print(f'{row["id"]} {row["state"]}/{row["stop_reason"]} steps={row["steps"]} {row["seconds"]}s kind={row["kind"]} '
              f'reached={row["reached"]} cited={row["cited"]} first={row["first_action"]} tools={",".join(row["tools"])}',
              flush=True)
    groups = {split: summary([r for r in rows if r["split"] == split]) for split in sorted({r["split"] for r in rows})}
    groups["ALL"] = summary(rows)
    out = {"dataset": args.dataset, "label": args.label, "employee": args.employee, "groups": groups, "rows": rows}
    print(json.dumps(groups, ensure_ascii=False, indent=1))
    if args.out:
        Path(args.out).write_text(json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
