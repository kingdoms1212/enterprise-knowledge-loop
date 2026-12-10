# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S063] 2026-12-10 Kiwi 형태소 키워드 색인: 청크·질문을 같은 분석기로 토큰화
"""Korean keyword tokens for the keyword index (knowledge.chunks.search_tokens) and for the question.

Kiwi splits a word into morphemes, so "규정은" and "규정을" both give "규정" and "인증서" gives "인증 서". Only content
morphemes are kept (nouns, roots, verb and adjective stems, foreign words, numbers), lower-cased. Codes such as
"E7731" are split by Kiwi into "E" and "7731", so ASCII words are also kept whole. The same rules run on chunks and
questions, which is all the keyword index needs. Text is only analysed: nothing in it is interpreted.

kiwipiepy has no Windows ARM64 build. When it cannot be imported here, EKL_KIWI_PYTHON may name another Python
that has it (an x64 Python on the same machine); a helper process then runs Kiwi and answers over stdin/stdout.
"""
import json
import os
import re
import subprocess
import sys
from threading import Lock

KEEP_TAGS = ("NNG", "NNP", "NR", "SL", "SN", "SH", "XR", "VV", "VA")
ASCII_WORD = re.compile(r"[A-Za-z0-9]{2,}")
MAX_TEXT = 4000
MAX_TEXTS = 64


def tokens_of(text: str, morphemes) -> str:
    """morphemes: (form, tag) pairs from Kiwi. Returns space-separated tokens in text order."""
    out = []
    for form, tag in morphemes:
        base = tag.split("-")[0]
        if base in KEEP_TAGS and form.strip():
            out.append(form.lower())
    out.extend(word.lower() for word in ASCII_WORD.findall(text))
    return " ".join(out)


class MorphUnavailable(Exception):
    pass


class _InProcess:
    def __init__(self, kiwi, version: str):
        self.kiwi = kiwi
        self.analyzer = "kiwi-" + version
        self.lock = Lock()

    def tokenize(self, texts: list[str]) -> list[str]:
        with self.lock:
            return [tokens_of(text, [(t.form, t.tag) for t in self.kiwi.tokenize(text)]) for text in texts]


class _Helper:
    """Kiwi in another Python. One request at a time; the process is restarted after a failure."""

    def __init__(self, python: str):
        self.python = python
        self.lock = Lock()
        self.process = None
        self.analyzer = None

    def _start(self):
        helper = os.path.join(os.path.dirname(os.path.abspath(__file__)), "kiwi_helper.py")
        env = {**os.environ, "PYTHONIOENCODING": "utf-8", "PYTHONUTF8": "1"}
        self.process = subprocess.Popen([self.python, "-I", "-X", "utf8", helper], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                        stderr=subprocess.DEVNULL, text=True, encoding="utf-8", env=env)
        ready = json.loads(self.process.stdout.readline() or "{}")
        if "ready" not in ready:
            self._stop()
            raise MorphUnavailable("kiwi helper did not start")
        self.analyzer = "kiwi-" + ready["ready"]

    def _stop(self):
        if self.process:
            self.process.kill()
        self.process = None

    def start(self):
        with self.lock:
            if self.process is None:
                self._start()

    def tokenize(self, texts: list[str]) -> list[str]:
        with self.lock:
            try:
                if self.process is None or self.process.poll() is not None:
                    self._start()
                self.process.stdin.write(json.dumps({"texts": texts}, ensure_ascii=False) + "\n")
                self.process.stdin.flush()
                answer = json.loads(self.process.stdout.readline() or "{}")
            except (OSError, ValueError) as error:
                self._stop()
                raise MorphUnavailable("kiwi helper failed") from error
            tokens = answer.get("tokens")
            if not isinstance(tokens, list) or len(tokens) != len(texts) or not all(isinstance(t, str) for t in tokens):
                self._stop()
                raise MorphUnavailable("invalid kiwi helper answer")
            return tokens


def morph_from_env():
    """In-process Kiwi, else the helper named by EKL_KIWI_PYTHON, else None (keyword tokens unavailable)."""
    try:
        import kiwipiepy
        from kiwipiepy import Kiwi
        return _InProcess(Kiwi(), kiwipiepy.__version__)
    except ImportError:
        pass
    python = os.environ.get("EKL_KIWI_PYTHON")
    if not python:
        return None
    helper = _Helper(python)
    try:
        helper.start()
    except (OSError, MorphUnavailable):
        print("kiwi helper unavailable", file=sys.stderr)
        return None
    return helper
