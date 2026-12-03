-- P1-7 수요조사·출시 후 성과 비교: 출시 알림을 보내는 시점의 투표·신청·의견 집계를 한 번만 보존한다.
-- 기존 발송 기록(V28)에는 당시 집계가 없으므로 행을 만들지 않는다(복원 불가). 개인별 투표 선택·신청자는 저장하지 않고 합계만 남긴다.
CREATE TABLE community_launch_snapshots (
  post_id BIGINT PRIMARY KEY REFERENCES community_launches (post_id) ON DELETE CASCADE,
  voter_count INTEGER NOT NULL,
  yes_count INTEGER NOT NULL,
  conditional_count INTEGER NOT NULL,
  no_count INTEGER NOT NULL,
  subscriber_count INTEGER NOT NULL,
  opinion_count INTEGER NOT NULL,
  captured_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_community_launch_snapshots_votes CHECK (yes_count >= 0 AND conditional_count >= 0 AND no_count >= 0
    AND voter_count = yes_count + conditional_count + no_count),
  CONSTRAINT ck_community_launch_snapshots_counts CHECK (subscriber_count >= 0 AND opinion_count >= 0)
);
COMMENT ON TABLE community_launch_snapshots IS '출시 알림 발송 시점(WEBTER 기록 시각)의 투표·출시 알림 신청·공개 의견 집계. 외부 서비스의 실제 배포 시각이 아니며 발송 기록과 같은 트랜잭션에서 한 번만 저장한다';
