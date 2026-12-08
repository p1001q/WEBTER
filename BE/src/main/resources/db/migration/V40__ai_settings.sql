-- AI 기능(등록 자동 채우기·Launch Check·누비)의 회원별 일일 한도. 운영진 페이지에서 바꾼다. 한도 0은 기능 중지다.
CREATE TABLE ai_settings (
  settings_id SMALLINT PRIMARY KEY,
  autofill_daily_limit INTEGER NOT NULL DEFAULT 5,
  launch_check_daily_limit INTEGER NOT NULL DEFAULT 5,
  nubi_daily_limit INTEGER NOT NULL DEFAULT 20,
  -- Gemini 기반 기능(등록 자동 채우기·누비)의 사용 마스터 스위치. 기본은 꺼짐이다(공급자 약관의 연령 조건 확인 전까지).
  ai_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  -- 켜진 상태에서 허용 계정(ai_allowed_users)만 쓰게 할지. 기본은 허용 계정만이다.
  allowlist_only BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_by UUID REFERENCES users (user_id) ON DELETE SET NULL,
  CONSTRAINT ck_ai_settings_single CHECK (settings_id = 1),
  CONSTRAINT ck_ai_settings_autofill CHECK (autofill_daily_limit BETWEEN 0 AND 100),
  CONSTRAINT ck_ai_settings_launch CHECK (launch_check_daily_limit BETWEEN 0 AND 100),
  CONSTRAINT ck_ai_settings_nubi CHECK (nubi_daily_limit BETWEEN 0 AND 200)
);
INSERT INTO ai_settings (settings_id) VALUES (1);
COMMENT ON TABLE ai_settings IS 'AI 기능별 회원 일일 한도(단일 행)';

-- 사용이 켜진 상태에서도 허용 계정만 쓰게 하는 모드의 허용 목록(운영진이 관리)
CREATE TABLE ai_allowed_users (
  user_id UUID PRIMARY KEY REFERENCES users (user_id) ON DELETE CASCADE,
  added_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  added_by UUID REFERENCES users (user_id) ON DELETE SET NULL
);
COMMENT ON TABLE ai_allowed_users IS 'AI 기능 허용 계정 목록';
