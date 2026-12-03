-- 4차 QA: 개발 회고 공개/비공개. 기존 회고는 모두 비공개로 보존하고, 새 회고는 작성 때마다 공개 여부를 직접 고른다(기본값 없음).
ALTER TABLE user_reflections ADD COLUMN is_public boolean NOT NULL DEFAULT false;
ALTER TABLE user_reflections ALTER COLUMN is_public DROP DEFAULT;
COMMENT ON COLUMN user_reflections.is_public IS '서비스 상세의 제작 회고 탭 공개 여부. 기존 회고는 false로 시작한다';
-- 서비스 상세의 공개 회고 목록(최근 수정순)
CREATE INDEX ix_user_reflections_public ON user_reflections(service_id, updated_at DESC, reflection_id) WHERE is_public;
