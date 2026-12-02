# 검증 게이트웨이: Ollama 앞에서 TLS 종단, 요청 서명 검사, 허용 모델·경로 제한 (LLM 보안 전략 5장)
# 기준 이미지는 digest로 고정한다(2026-12-02 arm64).
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app
COPY requirements.lock .
RUN pip install --no-cache-dir --no-deps -r requirements.lock
COPY gateway ./gateway
RUN useradd --system --uid 10001 --no-create-home gateway
USER 10001:10001
EXPOSE 11443
HEALTHCHECK --interval=10s --timeout=3s --retries=6 CMD python -c "import ssl,urllib.request;urllib.request.urlopen('https://localhost:11443/healthz',context=ssl.create_default_context(cafile='/run/certs/ca.crt'),timeout=2)"
CMD ["uvicorn", "gateway.app:main", "--factory", "--host", "0.0.0.0", "--port", "11443", \
     "--ssl-certfile", "/run/certs/gateway.crt", "--ssl-keyfile", "/run/certs/gateway.key", \
     "--no-access-log", "--no-server-header", "--limit-concurrency", "64", "--timeout-keep-alive", "5"]
