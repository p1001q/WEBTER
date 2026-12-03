-- 소통터 게시글 공통 구조(사용자 게시판·개발자 게시판·웹터 공개 건의). 기존 데이터는 바꾸지 않고 새 테이블만 더한다.

CREATE TABLE community_posts (
  post_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  board VARCHAR(12) NOT NULL,
  author_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  title VARCHAR(60) NOT NULL,
  body TEXT NOT NULL DEFAULT '',
  images JSONB NOT NULL DEFAULT '[]'::jsonb,
  opinion_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  opinion_force_disabled BOOLEAN NOT NULL DEFAULT FALSE,
  survey_url VARCHAR(500),
  poll_closed_at TIMESTAMPTZ,
  suggestion_status VARCHAR(20),
  status_version INTEGER NOT NULL DEFAULT 0,
  official_answer TEXT,
  answered_at TIMESTAMPTZ,
  answered_by UUID REFERENCES users (user_id) ON DELETE SET NULL,
  visibility_status VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
  hidden_reason TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_community_posts_board CHECK (board IN ('USER', 'DEVELOPER', 'SUGGESTION')),
  CONSTRAINT ck_community_posts_title CHECK (char_length(btrim(title)) BETWEEN 1 AND 60),
  CONSTRAINT ck_community_posts_body CHECK (char_length(body) <= 5000),
  CONSTRAINT ck_community_posts_images CHECK (jsonb_typeof(images) = 'array' AND jsonb_array_length(images) <= 5),
  CONSTRAINT ck_community_posts_visibility CHECK (visibility_status IN ('PUBLIC', 'TEMP_HIDDEN', 'HIDDEN')),
  CONSTRAINT ck_community_posts_survey CHECK (survey_url IS NULL OR (board = 'DEVELOPER' AND survey_url ~ '^https://')),
  CONSTRAINT ck_community_posts_poll CHECK (poll_closed_at IS NULL OR board = 'DEVELOPER'),
  CONSTRAINT ck_community_posts_suggestion CHECK (
    (board = 'SUGGESTION') = (suggestion_status IS NOT NULL)
    AND (suggestion_status IS NULL OR suggestion_status IN ('RECEIVED', 'REVIEWING', 'PLANNED', 'DONE', 'DECLINED'))
    AND (official_answer IS NULL OR board = 'SUGGESTION'))
);
CREATE INDEX ix_community_posts_board ON community_posts (board, created_at DESC, post_id DESC) WHERE visibility_status = 'PUBLIC';
CREATE INDEX ix_community_posts_author ON community_posts (author_id, created_at DESC);
COMMENT ON TABLE community_posts IS '소통터 게시글(USER 사용자, DEVELOPER 개발자, SUGGESTION 웹터 공개 건의). 게시판 유형은 바꿀 수 없다';
COMMENT ON COLUMN community_posts.images IS '공개 이미지 주소 배열(최대 5)';
COMMENT ON COLUMN community_posts.opinion_enabled IS '작성자의 의견 받기 설정(기본 켜짐)';
COMMENT ON COLUMN community_posts.opinion_force_disabled IS '운영진의 의견 강제 비활성화(작성자 설정보다 우선)';
COMMENT ON COLUMN community_posts.poll_closed_at IS '개발자 게시판 사용 의향 투표 종료 시각(재개 불가)';
COMMENT ON COLUMN community_posts.status_version IS '건의 상태 변경 횟수(알림 중복 방지 키)';

CREATE FUNCTION community_posts_board_immutable() RETURNS trigger AS $$
BEGIN
  IF NEW.board <> OLD.board THEN
    RAISE EXCEPTION 'community_posts.board cannot change';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_community_posts_board_immutable BEFORE UPDATE ON community_posts
  FOR EACH ROW EXECUTE FUNCTION community_posts_board_immutable();

-- 회원의 일별(KST) 게시글 등록 수. 글을 지워도 줄지 않는다(삭제 후 재등록으로 한도를 피하지 못하게 한다).
CREATE TABLE community_post_quota (
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  quota_date DATE NOT NULL,
  posted_count INTEGER NOT NULL,
  PRIMARY KEY (user_id, quota_date),
  CONSTRAINT ck_community_post_quota CHECK (posted_count BETWEEN 0 AND 5)
);
COMMENT ON TABLE community_post_quota IS '회원당 하루 5개 게시글 한도 집계';

-- 공감(사용자 게시판·공개 건의). 회원당 글 1회, 자기 글은 서비스 계층에서 거절한다.
CREATE TABLE community_empathies (
  post_id BIGINT NOT NULL REFERENCES community_posts (post_id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, user_id)
);
CREATE INDEX ix_community_empathies_user ON community_empathies (user_id);

-- 개발자 게시판 출시 알림 신청. 투표·의견으로 자동 신청되지 않는다.
CREATE TABLE community_launch_subscriptions (
  post_id BIGINT NOT NULL REFERENCES community_posts (post_id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, user_id)
);
CREATE INDEX ix_community_launch_subscriptions_user ON community_launch_subscriptions (user_id);

-- 개발자 게시판 사용 의향 투표. 회원당 글 1표, 개인별 선택은 어떤 API로도 공개하지 않는다.
CREATE TABLE community_votes (
  post_id BIGINT NOT NULL REFERENCES community_posts (post_id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  choice VARCHAR(12) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, user_id),
  CONSTRAINT ck_community_votes_choice CHECK (choice IN ('YES', 'CONDITIONAL', 'NO'))
);
CREATE INDEX ix_community_votes_user ON community_votes (user_id);

-- 소통터 전체 설정(행은 하나). 운영진이 의견 기능을 전체 차단한다.
CREATE TABLE community_settings (
  settings_id SMALLINT PRIMARY KEY,
  opinions_disabled BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_community_settings_single CHECK (settings_id = 1)
);
INSERT INTO community_settings (settings_id) VALUES (1);
