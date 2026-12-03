-- 개발자 게시판 수동 출시 알림 발송 기록. 게시글당 한 행이며 발송 후 출시 서비스 카드와 신청 종료의 기준이 된다.
CREATE TABLE community_launches (
  post_id BIGINT PRIMARY KEY REFERENCES community_posts (post_id) ON DELETE CASCADE,
  service_id BIGINT REFERENCES services (service_id) ON DELETE SET NULL,
  message VARCHAR(200),
  recipient_count INTEGER NOT NULL DEFAULT 0,
  sent_by UUID REFERENCES users (user_id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT ck_community_launches_message CHECK (message IS NULL OR char_length(message) <= 200)
);
COMMENT ON TABLE community_launches IS '소통터 수동 출시 알림 발송 기록(게시글당 1회). 서비스가 삭제돼도 발송 사실은 남는다';
