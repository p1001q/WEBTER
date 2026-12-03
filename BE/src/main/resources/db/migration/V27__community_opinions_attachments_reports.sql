-- 소통터 의견, 사용자 게시판 관련 서비스 첨부, 신고 대상 확장.

-- 의견 포스트잇: 회원당 글별 1개, 최대 300자. 답글·좋아요·멘션 없음.
CREATE TABLE community_opinions (
  opinion_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  post_id BIGINT NOT NULL REFERENCES community_posts (post_id) ON DELETE CASCADE,
  author_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  content VARCHAR(300) NOT NULL,
  visibility_status VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
  hidden_reason TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ux_community_opinions_member UNIQUE (post_id, author_id),
  CONSTRAINT ck_community_opinions_content CHECK (char_length(btrim(content)) BETWEEN 1 AND 300),
  CONSTRAINT ck_community_opinions_visibility CHECK (visibility_status IN ('PUBLIC', 'TEMP_HIDDEN', 'HIDDEN'))
);
CREATE INDEX ix_community_opinions_post ON community_opinions (post_id, created_at DESC, opinion_id DESC);
COMMENT ON TABLE community_opinions IS '소통터 의견(회원당 글별 1개)';

-- 사용자 게시판 관련 서비스 첨부. 기존 서비스 ID 참조이며 작성자 승인이 없다.
-- 첨부 제거는 이 연결만 지운다(원 서비스는 영향을 받지 않는다). 서비스가 삭제되면 연결도 함께 사라진다.
CREATE TABLE community_post_services (
  attachment_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  post_id BIGINT NOT NULL REFERENCES community_posts (post_id) ON DELETE CASCADE,
  service_id BIGINT NOT NULL REFERENCES services (service_id) ON DELETE CASCADE,
  attached_by UUID REFERENCES users (user_id) ON DELETE SET NULL,
  visibility_status VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
  hidden_reason TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ux_community_post_services UNIQUE (post_id, service_id),
  CONSTRAINT ck_community_post_services_visibility CHECK (visibility_status IN ('PUBLIC', 'TEMP_HIDDEN', 'HIDDEN'))
);
CREATE INDEX ix_community_post_services_by ON community_post_services (post_id, attached_by);
CREATE INDEX ix_community_post_services_service ON community_post_services (service_id);
COMMENT ON TABLE community_post_services IS '소통터 게시글에 첨부한 관련 서비스(게시글당 중복 불가, 회원당 글별 최대 3)';

-- 신고 대상에 소통터 게시글·의견·관련 서비스 첨부를 더한다. 대상이 사라지면 해당 ID만 비워진다.
ALTER TABLE reports DROP CONSTRAINT ck_reports_target_type;
ALTER TABLE reports DROP CONSTRAINT ck_reports_one_target;
ALTER TABLE reports DROP CONSTRAINT ck_reports_target_key;
ALTER TABLE reports
  ADD COLUMN target_post_id BIGINT,
  ADD COLUMN target_opinion_id BIGINT,
  ADD COLUMN target_post_service_id BIGINT,
  ADD CONSTRAINT fk_reports_post FOREIGN KEY (target_post_id) REFERENCES community_posts (post_id) ON DELETE SET NULL,
  ADD CONSTRAINT fk_reports_opinion FOREIGN KEY (target_opinion_id) REFERENCES community_opinions (opinion_id) ON DELETE SET NULL,
  ADD CONSTRAINT fk_reports_post_service FOREIGN KEY (target_post_service_id) REFERENCES community_post_services (attachment_id) ON DELETE SET NULL,
  ADD CONSTRAINT ck_reports_target_type CHECK (target_type IN
    ('SERVICE', 'REVIEW', 'REVIEW_REPLY', 'COMMENT', 'PROFILE', 'TEAM', 'COLLECTION',
     'COMMUNITY_POST', 'COMMUNITY_OPINION', 'POST_SERVICE')),
  ADD CONSTRAINT ck_reports_one_target CHECK (num_nonnulls(target_service_id, target_review_id,
    target_review_reply_id, target_comment_id, target_user_id, target_team_id, target_collection_id,
    target_post_id, target_opinion_id, target_post_service_id) <= 1),
  ADD CONSTRAINT ck_reports_target_key CHECK (
    (target_service_id IS NULL OR (target_type = 'SERVICE' AND target_key = target_service_id::text))
    AND (target_review_id IS NULL OR (target_type = 'REVIEW' AND target_key = target_review_id::text))
    AND (target_review_reply_id IS NULL OR (target_type = 'REVIEW_REPLY' AND target_key = target_review_reply_id::text))
    AND (target_comment_id IS NULL OR (target_type = 'COMMENT' AND target_key = target_comment_id::text))
    AND (target_user_id IS NULL OR (target_type = 'PROFILE' AND target_key = target_user_id::text))
    AND (target_team_id IS NULL OR (target_type = 'TEAM' AND target_key = target_team_id::text))
    AND (target_collection_id IS NULL OR (target_type = 'COLLECTION' AND target_key = target_collection_id::text))
    AND (target_post_id IS NULL OR (target_type = 'COMMUNITY_POST' AND target_key = target_post_id::text))
    AND (target_opinion_id IS NULL OR (target_type = 'COMMUNITY_OPINION' AND target_key = target_opinion_id::text))
    AND (target_post_service_id IS NULL OR (target_type = 'POST_SERVICE' AND target_key = target_post_service_id::text)));
COMMENT ON COLUMN reports.target_post_id IS '소통터 게시글 신고 대상';
COMMENT ON COLUMN reports.target_opinion_id IS '소통터 의견 신고 대상';
COMMENT ON COLUMN reports.target_post_service_id IS '소통터 관련 서비스 첨부 신고 대상';
