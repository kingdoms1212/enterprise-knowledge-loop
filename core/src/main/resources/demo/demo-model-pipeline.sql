-- 개발 내역: [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
-- Model pipeline for the demo organization: bge-m3 embedding (Ollama, 1024 dims), bge-reranker-v2-m3 (llama.cpp)
-- and qwen3:8b generation, all reached through the AI service and the HMAC gateway. Safe to run on every start.
-- It is only registered here. Switching to it needs a passing HOLDOUT evaluation run (release gate), and the
-- switch re-indexes every document; no gate result is seeded.
INSERT INTO ops.model_versions (id, role, name, local_path, checksum, runtime, embedding_dim, context_limit) VALUES
    ('90000000-0000-0000-0000-0000000000a1', 'EMBEDDING', 'bge-m3:latest', 'ollama:bge-m3:latest',
     '7d6f58682469e9b05a020f9e52cd9ba1abd6c99c4016dae95ade7d94b7420083', 'ollama', 1024, 8192),
    ('90000000-0000-0000-0000-0000000000a2', 'RERANKER', 'bge-reranker-v2-m3', 'llama.cpp:bge-reranker-v2-m3',
     'registry:bge-reranker-v2-m3', 'llama.cpp', NULL, 8192),
    ('90000000-0000-0000-0000-0000000000a3', 'GENERATION', 'qwen3:8b', 'ollama:qwen3:8b',
     'b3d9ba7c899cfd112df2574c6a91458a70b724c5e4e50dfffd75574b2d1648e7', 'ollama', NULL, 8192)
ON CONFLICT DO NOTHING;
INSERT INTO ops.pipeline_versions (id, code, parser_config, chunk_config, embedding_model_id, reranker_model_id,
    generation_model_id, prompt_id, index_namespace, config_hash)
VALUES ('90000000-0000-0000-0000-0000000000a4', 'demo-v2-model', '{}',
    '{"max_chars":1000,"keyword":"simple+prefix"}', '90000000-0000-0000-0000-0000000000a1',
    '90000000-0000-0000-0000-0000000000a2', '90000000-0000-0000-0000-0000000000a3', 'content-search-v1',
    'demo-v2-model', sha256('ekl-demo-pipeline-v2-model'))
ON CONFLICT DO NOTHING;
-- [S063] 2026-12-10 Same models, keyword index from Kiwi morphemes (the AI service's /internal/tokenize).
INSERT INTO ops.pipeline_versions (id, code, parser_config, chunk_config, embedding_model_id, reranker_model_id,
    generation_model_id, prompt_id, index_namespace, config_hash)
VALUES ('90000000-0000-0000-0000-0000000000a5', 'demo-v3-kiwi', '{}',
    '{"max_chars":1000,"keyword":"kiwi"}', '90000000-0000-0000-0000-0000000000a1',
    '90000000-0000-0000-0000-0000000000a2', '90000000-0000-0000-0000-0000000000a3', 'content-search-v1',
    'demo-v3-kiwi', sha256('ekl-demo-pipeline-v3-kiwi'))
ON CONFLICT DO NOTHING;
-- [S080] 2026-12-29 Same models and index settings as demo-v2-model, answer prompt content-search-v2 (the fix of a cause
-- found in another source is written with that source's own words). Activated only through the release gate.
INSERT INTO ops.pipeline_versions (id, code, parser_config, chunk_config, embedding_model_id, reranker_model_id,
    generation_model_id, prompt_id, index_namespace, config_hash)
VALUES ('90000000-0000-0000-0000-0000000000a6', 'demo-v4-answer', '{}',
    '{"max_chars":1000,"keyword":"simple+prefix"}', '90000000-0000-0000-0000-0000000000a1',
    '90000000-0000-0000-0000-0000000000a2', '90000000-0000-0000-0000-0000000000a3', 'content-search-v2',
    'demo-v4-answer', sha256('ekl-demo-pipeline-v4-answer'))
ON CONFLICT DO NOTHING;
