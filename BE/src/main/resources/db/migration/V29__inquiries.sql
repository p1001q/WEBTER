-- 비공개 운영 문의(제재 이의 제기 포함)와 비공개 첨부. 첨부는 공개 이미지 경로(uploads/)와 분리된 private/ 경로에 두고
-- 인증된 다운로드 API로만 내려준다.
CREATE TABLE inquiries (
  inquiry_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  author_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  kind VARCHAR(24) NOT NULL,
  appeal BOOLEAN NOT NULL DEFAULT FALSE,
  appeal_account_status VARCHAR(30),
  title VARCHAR(60) NOT NULL,
  body VARCHAR(2000) NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'RECEIVED',
  answer TEXT,
  answered_by UUID REFERENCES users (user_id) ON DELETE SET NULL,
  answered_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_inquiries_kind CHECK (kind IN ('ACCOUNT', 'SERVICE_REGISTRATION', 'BUG', 'SANCTION', 'OTHER')),
  CONSTRAINT ck_inquiries_status CHECK (status IN ('RECEIVED', 'IN_PROGRESS', 'ANSWERED')),
  CONSTRAINT ck_inquiries_title CHECK (char_length(btrim(title)) BETWEEN 1 AND 60),
  CONSTRAINT ck_inquiries_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 2000),
  CONSTRAINT ck_inquiries_answer CHECK ((status = 'ANSWERED') = (answer IS NOT NULL)),
  CONSTRAINT ck_inquiries_appeal_kind CHECK (NOT appeal OR kind = 'SANCTION')
);
CREATE INDEX ix_inquiries_author ON inquiries (author_id, created_at DESC);
CREATE INDEX ix_inquiries_queue ON inquiries (status, created_at);
COMMENT ON TABLE inquiries IS '비공개 운영 문의. 작성자와 운영진만 열람한다';

CREATE TABLE inquiry_attachments (
  attachment_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  inquiry_id BIGINT REFERENCES inquiries (inquiry_id) ON DELETE SET NULL,
  uploader_id UUID REFERENCES users (user_id) ON DELETE SET NULL,
  object_key TEXT NOT NULL UNIQUE,
  content_type VARCHAR(20) NOT NULL,
  size_bytes BIGINT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_inquiry_attachments_type CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp')),
  CONSTRAINT ck_inquiry_attachments_key CHECK (object_key LIKE 'private/inquiries/%')
);
CREATE INDEX ix_inquiry_attachments_inquiry ON inquiry_attachments (inquiry_id);
CREATE INDEX ix_inquiry_attachments_orphan ON inquiry_attachments (created_at) WHERE inquiry_id IS NULL;
COMMENT ON TABLE inquiry_attachments IS '비공개 문의 첨부 이미지(문의당 최대 3장). inquiry_id가 비면 미연결 임시본·정리 대상이다';
