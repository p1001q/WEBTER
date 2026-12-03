-- P1-6 운영진: 조치 이력의 변경 전후 상태와 불변성, 신고 대상의 '검토 중' 표시. 기존 데이터는 바꾸지 않는다.

ALTER TABLE moderation_actions ALTER COLUMN target_type TYPE VARCHAR(30);
ALTER TABLE moderation_actions
  ADD COLUMN before_state TEXT,
  ADD COLUMN after_state TEXT;
COMMENT ON COLUMN moderation_actions.before_state IS '조치 직전 상태(JSON 문자열, 개인정보 최소화)';
COMMENT ON COLUMN moderation_actions.after_state IS '조치 직후 상태(JSON 문자열, 개인정보 최소화)';
CREATE INDEX ix_moderation_created ON moderation_actions (created_at DESC, moderation_action_id DESC);
CREATE INDEX ix_moderation_actor ON moderation_actions (actor_id, created_at DESC) WHERE actor_id IS NOT NULL;

-- 이력은 추가만 한다. 기록된 내용의 수정·삭제는 막고, 신고·운영진 계정이 사라질 때 외래키가 참조를 비우는 것만 허용한다.
-- webter.audit_maintenance=on 은 시연 데이터 초기화처럼 개발자가 트랜잭션 안에서 의도적으로 켜는 경우에만 쓴다(운영진 화면·API에는 없다).
CREATE FUNCTION moderation_actions_append_only() RETURNS trigger AS $$
BEGIN
  IF current_setting('webter.audit_maintenance', true) = 'on' THEN
    IF TG_OP = 'DELETE' THEN
      RETURN OLD;
    END IF;
    RETURN NEW;
  END IF;
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'moderation_actions is append-only';
  END IF;
  IF NEW.moderation_action_id IS DISTINCT FROM OLD.moderation_action_id
     OR NEW.target_type IS DISTINCT FROM OLD.target_type
     OR NEW.target_key IS DISTINCT FROM OLD.target_key
     OR NEW.action_type IS DISTINCT FROM OLD.action_type
     OR NEW.reason IS DISTINCT FROM OLD.reason
     OR NEW.is_automatic IS DISTINCT FROM OLD.is_automatic
     OR NEW.created_at IS DISTINCT FROM OLD.created_at
     OR NEW.before_state IS DISTINCT FROM OLD.before_state
     OR NEW.after_state IS DISTINCT FROM OLD.after_state
     OR (NEW.report_id IS NOT NULL AND NEW.report_id IS DISTINCT FROM OLD.report_id)
     OR (NEW.actor_id IS NOT NULL AND NEW.actor_id IS DISTINCT FROM OLD.actor_id) THEN
    RAISE EXCEPTION 'moderation_actions is append-only';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_moderation_actions_append_only BEFORE UPDATE OR DELETE ON moderation_actions
  FOR EACH ROW EXECUTE FUNCTION moderation_actions_append_only();

-- 신고 대상별 '검토 중' 표시. 대기(미처리 신고 있음)/검토 중(이 표시 있음)/처리 완료(미처리 신고 없음)를 목록에서 구분한다.
CREATE TABLE report_reviews (
  target_type VARCHAR(20) NOT NULL,
  target_key TEXT NOT NULL,
  admin_id UUID REFERENCES users (user_id) ON DELETE SET NULL,
  started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (target_type, target_key)
);
COMMENT ON TABLE report_reviews IS '운영진이 검토를 시작한 신고 대상. 대상에 조치하면 지워진다';
