-- 회원·기능별 일일 사용 횟수(한국 시간 기준 날짜). 성공한 요청과 진행 중인 요청만 센다. 사용자 입력·응답 내용은 담지 않는다.
CREATE TABLE ai_daily_usage (
  user_id UUID NOT NULL,
  feature VARCHAR(30) NOT NULL,
  usage_day DATE NOT NULL,
  used INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, feature, usage_day),
  CONSTRAINT ck_ai_daily_used CHECK (used >= 0)
);
CREATE INDEX ix_ai_daily_usage_day ON ai_daily_usage (usage_day);
COMMENT ON TABLE ai_daily_usage IS 'AI 기능 회원별 일일 사용 횟수';
