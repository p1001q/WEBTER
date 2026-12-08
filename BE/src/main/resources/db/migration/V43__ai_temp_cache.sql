-- 24시간 임시 결과 캐시(AI 자동 채우기·Launch Check). 키는 회원·기능·입력의 해시이며 입력 원문은 저장하지 않는다.
-- 영구 이력이 아니라 만료되면 지운다.
CREATE TABLE ai_temp_cache (
  cache_key CHAR(64) PRIMARY KEY,
  feature VARCHAR(30) NOT NULL,
  result TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ai_temp_cache_expires ON ai_temp_cache (expires_at);
COMMENT ON TABLE ai_temp_cache IS 'AI·진단 결과 24시간 임시 캐시';
