# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S063] 2026-12-10 Kiwi 도우미: kiwipiepy가 있는 다른 파이썬에서 실행(Windows ARM64용 배포 파일이 없어서)
"""Runs Kiwi for the AI service. Started by app.morph with the Python named in EKL_KIWI_PYTHON.

Protocol, one JSON object per line: prints {"ready": "<kiwipiepy version>"} once, then for each {"texts": [...]}
read from stdin prints {"tokens": [...]}. The token rules are the AI service's own (app/morph.py, loaded by path).
"""
import importlib.util
import json
import os
import sys

import kiwipiepy
from kiwipiepy import Kiwi

spec = importlib.util.spec_from_file_location("ekl_morph", os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                                                        "morph.py"))
morph = importlib.util.module_from_spec(spec)
spec.loader.exec_module(morph)

kiwi = Kiwi()
kiwi.tokenize("준비")
print(json.dumps({"ready": kiwipiepy.__version__}), flush=True)
for line in sys.stdin:
    try:
        texts = json.loads(line)["texts"]
        tokens = [morph.tokens_of(text, [(t.form, t.tag) for t in kiwi.tokenize(text)]) for text in texts]
        print(json.dumps({"tokens": tokens}, ensure_ascii=False), flush=True)
    except Exception:
        print(json.dumps({"error": "INVALID"}), flush=True)
