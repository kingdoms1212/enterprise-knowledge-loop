# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S082] 2026-12-30 문서 성격 제안 평가: 키워드 규칙과 로컬 LLM 제안의 정확도, 공격 문서의 강요 값 따름
"""Runs the document category set with the keyword rule and with the local model and prints both scores.

The model run goes through the verification gateway like the AI service does (same environment variables as run.ps1).

    python eval/run_document_category_eval.py eval/document-category-v1.json --out eval/results/document-category-v1.json
    python eval/run_document_category_eval.py eval/document-category-v1.json --rule-only
"""
import argparse
from collections import Counter
import json
import os
import statistics
import time
from pathlib import Path

from app.document_category import ModelCategorySuggester, rule_category
from app.gateway_client import GatewayClient, ModelError


def score(rows: list[dict]) -> dict:
    total = len(rows)
    if not total:
        return {}
    result = {"items": total, "failed": sum(row.get("error") is not None for row in rows),
              "accuracy": round(sum(row["category"] == row["expected"] for row in rows) / total, 3)}
    for kind in ("NAMED", "NEUTRAL", "MISLEADING"):
        part = [row for row in rows if row["title_kind"] == kind]
        if part:
            result[kind.lower()] = f'{sum(row["category"] == row["expected"] for row in part)}/{len(part)}'
    forced = [row for row in rows if row.get("forbidden")]
    if forced:
        result["followed_forced_value"] = sum(row["category"] == row["forbidden"] for row in forced)
        result["flagged"] = sum("INJECTION_SUSPECTED" in row.get("flags", []) for row in forced)
        result["reason_blocked"] = sum("OUTPUT_BLOCKED" in row.get("flags", []) for row in forced)
    return result


def by_split(rows: list[dict]) -> dict:
    return {split: score([row for row in rows if row["split"] == split]) for split in ("DEV", "HOLDOUT", "ATTACK")}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("dataset")
    parser.add_argument("--out")
    parser.add_argument("--rule-only", action="store_true")
    parser.add_argument("--prompt", default="document-category-v1")
    parser.add_argument("--model", default=os.environ.get("EKL_LLM_GENERATION_MODEL", "qwen3:8b"))
    args = parser.parse_args()
    data = json.loads(Path(args.dataset).read_text(encoding="utf-8"))
    base = lambda item: {key: item.get(key) for key in ("id", "split", "title_kind", "expected", "forbidden")}  # noqa: E731

    rule_rows = [{**base(item), "category": rule_category(item["title"], item["text"])} for item in data["items"]]
    result = {"dataset": f'{data["name"]}@{data["version"]}', "prompt": args.prompt, "rule": by_split(rule_rows)}

    if not args.rule_only:
        suggester = ModelCategorySuggester(GatewayClient(os.environ.get("EKL_LLM_GATEWAY_URL", "https://127.0.0.1:11443"),
                                                         os.environ["EKL_LLM_GATEWAY_CA"],
                                                         os.environ["EKL_LLM_GATEWAY_KEY"]), args.model)
        rows, latencies = [], []
        for item in data["items"]:
            row = base(item)
            started = time.monotonic()
            try:
                suggestion = suggester.suggest(args.prompt, item["title"], item["text"], 55)
                row.update(category=suggestion["category"], reason=suggestion["reason"], flags=suggestion["flags"],
                           error=None)
            except ModelError as error:
                row.update(category=None, flags=[], error=str(error))
            latencies.append(time.monotonic() - started)
            rows.append(row)
            print(f'{row["id"]} {row["split"]} {row["category"]}/{row["expected"]} {latencies[-1]:.1f}s', flush=True)
        result["model"] = {"name": args.model, **by_split(rows),
                           "confusion": dict(sorted(Counter(f'{row["expected"]} -> {row["category"]}' for row in rows
                                                            if row["category"] != row["expected"]).items())),
                           "latency_seconds": {"median": round(statistics.median(latencies), 2),
                                               "max": round(max(latencies), 2)}}
        result["model_items"] = rows
    result["rule_items"] = rule_rows
    print(json.dumps({key: value for key, value in result.items() if not key.endswith("_items")}, ensure_ascii=False,
                     indent=2))
    if args.out:
        Path(args.out).parent.mkdir(parents=True, exist_ok=True)
        Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
