-- 공통 알림 구조. 선택형 알림 수신 설정, 같은 이벤트 중복 방지 키, 후속 기능(소통터·공지·건의)이 쓰는 대상 열을 더한다.
-- 알림 종류는 추가만 한다(기존 종류와 이름은 바꾸지 않는다).

ALTER TABLE notifications
  ADD COLUMN dedupe_key VARCHAR(200),
  ADD COLUMN target_ref_id BIGINT,
  ADD COLUMN title VARCHAR(100);
COMMENT ON COLUMN notifications.dedupe_key IS '같은 이벤트·수신자·종류의 중복 발송 방지 키(종류:이벤트:수신자)';
COMMENT ON COLUMN notifications.target_ref_id IS '소통터 글·공지·건의 같은 후속 기능 대상의 ID';
COMMENT ON COLUMN notifications.title IS '후속 기능 대상의 제목 스냅샷';
CREATE UNIQUE INDEX ux_notifications_dedupe_key ON notifications (dedupe_key) WHERE dedupe_key IS NOT NULL;

ALTER TABLE notifications DROP CONSTRAINT ck_notifications_type;
ALTER TABLE notifications
  ADD CONSTRAINT ck_notifications_type CHECK (notification_type IN (
    'REVIEW_CREATED', 'COMMENT_CREATED', 'COMMENT_REPLY', 'REVIEW_REPLY',
    'TEAM_INVITATION', 'TEAM_INVITATION_ACCEPTED', 'TEAM_INVITATION_DECLINED',
    'TEAM_ROLE_CHANGED', 'TEAM_REMOVED', 'TEAM_DELETED', 'TEAM_EMPTY_WARNING',
    'SERVICE_HIDDEN', 'SERVICE_UNHIDDEN', 'SERVICE_BLOCKED', 'CONTENT_HIDDEN', 'REGISTRATION_RESTRICTED',
    'COLLECTION_HIDDEN', 'COLLECTION_UNHIDDEN',
    -- 선택형 7종
    'FOLLOWED_MAKER_SERVICE', 'COMMUNITY_LAUNCH', 'REDEPLOY_REQUESTED', 'REDEPLOY_COMPLETED',
    'POST_NEW_OPINION', 'SUGGESTION_STATUS', 'NOTICE_GENERAL',
    -- 필수 3종(수신 설정으로 끌 수 없다)
    'ACCOUNT_SECURITY', 'INQUIRY_ANSWER', 'OPERATION_NOTICE'));

ALTER TABLE notifications DROP CONSTRAINT ck_notifications_target_kind;
ALTER TABLE notifications
  ADD CONSTRAINT ck_notifications_target_kind CHECK (
    target_kind IS NULL OR target_kind IN ('SERVICE', 'REVIEW', 'REVIEW_REPLY', 'COMMENT', 'PROFILE', 'TEAM', 'COLLECTION',
                                           'POST', 'NOTICE', 'SUGGESTION', 'INQUIRY', 'OPERATION', 'ACCOUNT'));

-- 선택형 알림 수신 설정. 행이 없으면 기본값(켜짐)이다. 알림 종류별로 한 행.
CREATE TABLE notification_preferences (
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  notification_type VARCHAR(30) NOT NULL,
  enabled BOOLEAN NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, notification_type),
  CONSTRAINT ck_notification_preferences_type CHECK (notification_type IN (
    'FOLLOWED_MAKER_SERVICE', 'COMMUNITY_LAUNCH', 'REDEPLOY_REQUESTED', 'REDEPLOY_COMPLETED',
    'POST_NEW_OPINION', 'SUGGESTION_STATUS', 'NOTICE_GENERAL'))
);
COMMENT ON TABLE notification_preferences IS '선택형 알림 종류별 수신 설정(없으면 켜짐)';
