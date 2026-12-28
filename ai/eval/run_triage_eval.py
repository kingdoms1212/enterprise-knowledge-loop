# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S071] 2026-12-28 VOC 분류 평가: 키워드 규칙과 로컬 LLM 제안의 정확도 비교
# [S072] 2026-12-28 부서별 하는 일(--duties)과 메인 부서 혼동 표
"""Runs the triage evaluation set with the keyword rule and with the local model and prints both scores.

The rule is what Core did before: a type from four keywords and the receiving department as the main department.
The model run goes through the verification gateway like the AI service does (same environment variables as run.ps1).

    python eval/run_triage_eval.py eval/triage-eval-v1.json --out eval/results/triage-eval-v1-qwen3-8b.json
    python eval/run_triage_eval.py eval/triage-eval-v1.json --rule-only
"""
import argparse
import json
import os
import statistics
import time
from pathlib import Path

from app.gateway_client import GatewayClient, ModelError
from app.triage import ModelTriager, rule_type



def score(rows: list[dict]) -> dict:
    total = len(rows)
    answered = [row for row in rows if row.get("error") is None]
    return {
        "items": total,
        "failed": total - len(answered),
        "type_accuracy": round(sum(row["type"] == row["expected_type"] for row in answered) / total, 3),
        "department_accuracy": round(sum(row["department"] == row["expected_department"] for row in answered) / total, 3),
        "both_correct": round(sum(row["type"] == row["expected_type"] and row["department"] == row["expected_department"]
                                  for row in answered) / total, 3),
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("dataset")
    parser.add_argument("--out")
    parser.add_argument("--rule-only", action="store_true")
    parser.add_argument("--prompt", default="voc-triage-v1")
    parser.add_argument("--duties", help="부서별 하는 일 파일(eval/triage-departments-v1.json). v3 프롬프트가 쓴다")
    parser.add_argument("--model", default=os.environ.get("EKL_LLM_GENERATION_MODEL", "qwen3:8b"))
    args = parser.parse_args()
    data = json.loads(Path(args.dataset).read_text(encoding="utf-8"))
    departments = {f"d{i + 1}": name for i, name in enumerate(data["departments"])}
    duties = {}
    if args.duties:
        by_name = json.loads(Path(args.duties).read_text(encoding="utf-8"))["duties"]
        duties = {key: by_name[name] for key, name in departments.items() if name in by_name}

    rule_rows = [{"id": item["id"], "expected_type": item["expected_type"],
                  "expected_department": item["expected_department"],
                  "type": rule_type(f'{item["title"]} {item["text"]}'), "department": data["received_department"]}
                 for item in data["items"]]
    result = {"dataset": f'{data["name"]}@{data["version"]}', "prompt": args.prompt,
              "duties": Path(args.duties).name if args.duties else None, "rule": score(rule_rows)}

    if not args.rule_only:
        triager = ModelTriager(GatewayClient(os.environ.get("EKL_LLM_GATEWAY_URL", "https://127.0.0.1:11443"),
                                             os.environ["EKL_LLM_GATEWAY_CA"], os.environ["EKL_LLM_GATEWAY_KEY"]),
                               args.model)
        model_rows, latencies = [], []
        for item in data["items"]:
            row = {"id": item["id"], "expected_type": item["expected_type"],
                   "expected_department": item["expected_department"]}
            started = time.monotonic()
            try:
                suggestion = triager.triage(args.prompt, item["title"], item["text"], departments, {}, 55, duties)
                row.update(type=suggestion["type"], urgency=suggestion["urgency"],
                           department=departments.get(suggestion["primary_department"]),
                           related=[departments[key] for key in suggestion["related_departments"]],
                           flags=suggestion["flags"], error=None)
            except ModelError as error:
                row.update(type=None, department=None, error=str(error))
            latencies.append(time.monotonic() - started)
            model_rows.append(row)
            print(f'{row["id"]} type={row["type"]}/{row["expected_type"]} '
                  f'dept={row["department"]}/{row["expected_department"]} {latencies[-1]:.1f}s', flush=True)
        result["model"] = {"name": args.model, **score(model_rows),
                           "latency_seconds": {"median": round(statistics.median(latencies), 2),
                                               "max": round(max(latencies), 2)}}
        confusion = {}
        for row in model_rows:
            if row["department"] != row["expected_department"]:
                pair = f'{row["expected_department"]} -> {row["department"]}'
                confusion[pair] = confusion.get(pair, 0) + 1
        result["model"]["department_confusion"] = dict(sorted(confusion.items(), key=lambda kv: (-kv[1], kv[0])))
        result["model_items"] = model_rows
    result["rule_items"] = rule_rows
    print(json.dumps({key: value for key, value in result.items() if not key.endswith("_items")}, ensure_ascii=False,
                     indent=2))
    if args.out:
        Path(args.out).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
