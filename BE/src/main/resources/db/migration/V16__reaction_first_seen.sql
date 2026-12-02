-- 반응 재등록으로 기간별 순위를 올리는 것을 막는다(정책 DATA-034).
-- 같은 회원이 같은 서비스에 저장·추천을 취소했다가 다시 해도 점수 반영 시각은 최초 등록 시각을 유지한다.
-- 현재 유효한 반응만 점수에 들어가는 규칙과 취소가 벌점이 아니라는 규칙은 그대로다.
CREATE TABLE reaction_first_seen (
  user_id UUID NOT NULL,
  service_id BIGINT NOT NULL,
  kind VARCHAR(20) NOT NULL,
  first_at TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (user_id, service_id, kind),
  FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
  FOREIGN KEY (service_id) REFERENCES services (service_id) ON DELETE CASCADE
);
COMMENT ON TABLE reaction_first_seen IS '저장(SAVE)·추천(RECOMMEND)을 처음 등록한 시각. 취소·재등록해도 유지';

-- 기존 데이터의 최초 시각
INSERT INTO reaction_first_seen (user_id, service_id, kind, first_at)
SELECT user_id, service_id, 'SAVE', created_at FROM service_reactions WHERE reaction_type = 'SAVE'
ON CONFLICT DO NOTHING;
INSERT INTO reaction_first_seen (user_id, service_id, kind, first_at)
SELECT author_id, service_id, 'RECOMMEND', coalesce(recommended_at, created_at) FROM reviews
WHERE rating = 'RECOMMEND' AND author_id IS NOT NULL
ON CONFLICT DO NOTHING;

CREATE FUNCTION keep_save_first_seen() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE first TIMESTAMPTZ;
BEGIN
  IF NEW.reaction_type = 'SAVE' THEN
    INSERT INTO reaction_first_seen (user_id, service_id, kind, first_at)
    VALUES (NEW.user_id, NEW.service_id, 'SAVE', NEW.created_at)
    ON CONFLICT (user_id, service_id, kind) DO NOTHING;
    SELECT first_at INTO first FROM reaction_first_seen
    WHERE user_id = NEW.user_id AND service_id = NEW.service_id AND kind = 'SAVE';
    NEW.created_at := first;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_save_first_seen BEFORE INSERT ON service_reactions
FOR EACH ROW EXECUTE FUNCTION keep_save_first_seen();

CREATE FUNCTION keep_recommend_first_seen() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE first TIMESTAMPTZ;
BEGIN
  IF NEW.rating = 'RECOMMEND' AND NEW.author_id IS NOT NULL
     AND (TG_OP = 'INSERT' OR OLD.rating IS DISTINCT FROM 'RECOMMEND') THEN
    INSERT INTO reaction_first_seen (user_id, service_id, kind, first_at)
    VALUES (NEW.author_id, NEW.service_id, 'RECOMMEND', coalesce(NEW.recommended_at, now()))
    ON CONFLICT (user_id, service_id, kind) DO NOTHING;
    SELECT first_at INTO first FROM reaction_first_seen
    WHERE user_id = NEW.author_id AND service_id = NEW.service_id AND kind = 'RECOMMEND';
    NEW.recommended_at := first;
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_recommend_first_seen BEFORE INSERT OR UPDATE OF rating ON reviews
FOR EACH ROW EXECUTE FUNCTION keep_recommend_first_seen();
