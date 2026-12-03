-- 제작자 팔로우와 재배포 요청. 기존 데이터는 바꾸지 않고 새 테이블과 서비스의 중지 주기 열만 더한다.

-- 팔로우: 개인 회원이 개인 제작자 또는 팀을 팔로우한다. 대상은 둘 중 하나만 채운다.
-- 회원 탈퇴·팀 삭제 때 관계는 함께 지워진다.
CREATE TABLE user_follows (
  follow_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  follower_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  target_user_id UUID REFERENCES users (user_id) ON DELETE CASCADE,
  target_team_id BIGINT REFERENCES teams (team_id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_user_follows_one_target CHECK ((target_user_id IS NULL) <> (target_team_id IS NULL)),
  CONSTRAINT ck_user_follows_not_self CHECK (target_user_id IS NULL OR target_user_id <> follower_id)
);
CREATE UNIQUE INDEX ux_user_follows_user ON user_follows (follower_id, target_user_id) WHERE target_user_id IS NOT NULL;
CREATE UNIQUE INDEX ux_user_follows_team ON user_follows (follower_id, target_team_id) WHERE target_team_id IS NOT NULL;
CREATE INDEX ix_user_follows_target_user ON user_follows (target_user_id, created_at DESC, follow_id DESC) WHERE target_user_id IS NOT NULL;
CREATE INDEX ix_user_follows_target_team ON user_follows (target_team_id, created_at DESC, follow_id DESC) WHERE target_team_id IS NOT NULL;
CREATE INDEX ix_user_follows_follower ON user_follows (follower_id, created_at DESC, follow_id DESC);
COMMENT ON TABLE user_follows IS '제작자(개인·팀) 팔로우 관계. 승인 없이 즉시 맺고 공개 목록에 쓴다';

-- 서비스의 운영 중지 주기. 운영 중 -> 운영 중지로 바뀔 때마다 1 늘어난다(이미 중지된 서비스는 1주기로 본다).
ALTER TABLE services ADD COLUMN stop_cycle INTEGER NOT NULL DEFAULT 0;
UPDATE services SET stop_cycle = 1 WHERE availability_status = 'UNAVAILABLE';
COMMENT ON COLUMN services.stop_cycle IS '운영 중지 주기 번호(재배포 요청 구분용)';

-- 재배포 요청: 회원 x 서비스 x 중지 주기마다 한 행. 취소하면 CANCELED, 운영이 재개되면 COMPLETED가 된다.
CREATE TABLE redeploy_requests (
  request_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  service_id BIGINT NOT NULL REFERENCES services (service_id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  stop_cycle INTEGER NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_redeploy_requests_status CHECK (status IN ('ACTIVE', 'CANCELED', 'COMPLETED')),
  CONSTRAINT ux_redeploy_requests_cycle UNIQUE (service_id, user_id, stop_cycle)
);
CREATE INDEX ix_redeploy_requests_active ON redeploy_requests (service_id, stop_cycle) WHERE status = 'ACTIVE';
CREATE INDEX ix_redeploy_requests_user ON redeploy_requests (user_id);
COMMENT ON TABLE redeploy_requests IS '운영 중지 서비스의 재배포 요청(요청자 명단은 제작자에게 공개하지 않는다)';
