-- P1-6 공지사항. 운영진만 작성하고 모두 읽는다. 예약·개인 맞춤은 없다.
CREATE TABLE notices (
  notice_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  kind VARCHAR(12) NOT NULL DEFAULT 'GENERAL',
  title VARCHAR(100) NOT NULL,
  body TEXT NOT NULL,
  pinned BOOLEAN NOT NULL DEFAULT FALSE,
  author_id UUID REFERENCES users (user_id) ON DELETE SET NULL,
  -- 작성 시 선택한 내부 알림. NONE이면 보내지 않았다. 한 번 정해지면 바뀌지 않으며 수정으로는 다시 보내지 않는다.
  notify_mode VARCHAR(12) NOT NULL DEFAULT 'NONE',
  notified_at TIMESTAMPTZ,
  notified_count INTEGER,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_notices_kind CHECK (kind IN ('GENERAL', 'UPDATE', 'MAINTENANCE')),
  CONSTRAINT ck_notices_notify_mode CHECK (notify_mode IN ('NONE', 'GENERAL', 'OPERATION')),
  CONSTRAINT ck_notices_title CHECK (char_length(btrim(title)) BETWEEN 1 AND 100),
  CONSTRAINT ck_notices_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 5000)
);
CREATE INDEX ix_notices_list ON notices (pinned DESC, created_at DESC, notice_id DESC);
COMMENT ON TABLE notices IS '공지사항(GENERAL 일반, UPDATE 업데이트, MAINTENANCE 점검)';
COMMENT ON COLUMN notices.notify_mode IS '작성 시 내부 알림: NONE 안 보냄, GENERAL 일반 공지(선택형), OPERATION 필수 운영 안내';
