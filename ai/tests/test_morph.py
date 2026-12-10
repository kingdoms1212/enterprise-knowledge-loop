# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S063] 2026-12-10 Kiwi 형태소 키워드 토큰 시험
import os
import shutil

import pytest

from app.main import create_app
from app.morph import _Helper, tokens_of
from tests.test_internal_api import KEY_ID, SECRET, SignedClient, envelope


def test_rules_keep_content_morphemes_and_whole_codes():
    morphemes = [("결제", "NNG"), ("오류", "NNG"), ("E", "SL"), ("7731", "SN"), ("이", "JKS"), ("나", "VV"),
                 ("면", "EC"), ("PG", "SL"), ("인증", "NNG"), ("서", "NNG"), ("만료", "NNG"), ("를", "JKO"),
                 ("어떻", "VA-I")]
    assert tokens_of("결제 오류 E7731이 나면 PG 인증서 만료를", morphemes) == \
        "결제 오류 e 7731 나 pg 인증 서 만료 어떻 e7731 pg"


class FakeMorph:
    analyzer = "kiwi-test"

    def tokenize(self, texts):
        return [text.replace("은", "") for text in texts]


def test_tokenize_endpoint():
    client = SignedClient(create_app({KEY_ID: SECRET}, morph=FakeMorph()))
    response = client.post("/internal/tokenize", json={**envelope(), "texts": ["규정은"]})
    assert response.json() == {"analyzer": "kiwi-test", "tokens": ["규정"]}
    too_long = client.post("/internal/tokenize", json={**envelope(), "texts": ["가" * 4001]})
    assert too_long.status_code == 422


def test_without_kiwi_tokenize_is_unavailable():
    client = SignedClient(create_app({KEY_ID: SECRET}))
    response = client.post("/internal/tokenize", json={**envelope(), "texts": ["규정은"]})
    assert response.status_code == 503 and response.json() == {"detail": "MODEL_UNAVAILABLE"}


@pytest.mark.skipif(not os.environ.get("EKL_KIWI_PYTHON") or not shutil.which(os.environ.get("EKL_KIWI_PYTHON", "")),
                    reason="EKL_KIWI_PYTHON (a Python with kiwipiepy) is not set")
def test_helper_process_runs_kiwi():
    helper = _Helper(os.environ["EKL_KIWI_PYTHON"])
    helper.start()
    assert helper.analyzer.startswith("kiwi-")
    assert helper.tokenize(["휴가 규정은 어떻게 되나요?", "임베딩 서버 응답 지연"]) == \
        ["휴가 규정 어떻 되", "임베딩 서버 응답 지연"]
    helper._stop()
