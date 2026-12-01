-- 카테고리·태그·검색 개편. 운영 데이터를 지우지 않고 새 기준으로 옮긴다.

-- ============================================================
-- (1) 카테고리: 놀이·창작·생활·학습·도구·기타 6개
-- ============================================================
-- UTILITY는 도구(기존 PRODUCTIVITY 행), DEV_TOOLS는 기타(ETC)로 합친다.
-- 합쳐지는 행은 지우지 않고 비활성화한다(이력·외래키 보존).
CREATE TEMP TABLE category_merge ON COMMIT DROP AS
SELECT f.category_id AS from_id, t.category_id AS to_id
FROM categories f
JOIN categories t ON (f.code, t.code) IN (('UTILITY', 'PRODUCTIVITY'), ('DEV_TOOLS', 'ETC'));

-- 서비스 카테고리: 합친 뒤 같은 카테고리가 겹치면 앞선 것 하나만 남기고 1부터 다시 번호를 매긴다.
-- 첫 번째(대표) 카테고리는 그대로 첫 번째로 남는다.
CREATE TEMP TABLE service_categories_next ON COMMIT DROP AS
SELECT service_id, category_id,
       row_number() OVER (PARTITION BY service_id ORDER BY sort_order)::smallint AS sort_order
FROM (
  SELECT sc.service_id, coalesce(m.to_id, sc.category_id) AS category_id, min(sc.sort_order) AS sort_order
  FROM service_categories sc
  LEFT JOIN category_merge m ON m.from_id = sc.category_id
  WHERE sc.service_id IN (
    SELECT service_id FROM service_categories WHERE category_id IN (SELECT from_id FROM category_merge))
  GROUP BY 1, 2
) merged;

DELETE FROM service_categories WHERE service_id IN (SELECT service_id FROM service_categories_next);
INSERT INTO service_categories (service_id, category_id, sort_order)
SELECT service_id, category_id, sort_order FROM service_categories_next;

-- 관심 카테고리: 같은 방식으로 합치고 남는 행의 등록 시각을 유지한다.
CREATE TEMP TABLE user_interests_next ON COMMIT DROP AS
SELECT user_id, category_id,
       row_number() OVER (PARTITION BY user_id ORDER BY sort_order)::smallint AS sort_order, created_at
FROM (
  SELECT DISTINCT ON (ui.user_id, coalesce(m.to_id, ui.category_id))
         ui.user_id, coalesce(m.to_id, ui.category_id) AS category_id, ui.sort_order, ui.created_at
  FROM user_interests ui
  LEFT JOIN category_merge m ON m.from_id = ui.category_id
  WHERE ui.user_id IN (
    SELECT user_id FROM user_interests WHERE category_id IN (SELECT from_id FROM category_merge))
  ORDER BY ui.user_id, coalesce(m.to_id, ui.category_id), ui.sort_order
) merged;

DELETE FROM user_interests WHERE user_id IN (SELECT user_id FROM user_interests_next);
INSERT INTO user_interests (user_id, category_id, sort_order, created_at)
SELECT user_id, category_id, sort_order, created_at FROM user_interests_next;

-- 코드·이름·순서. sort_order는 고유해야 하므로 겹치지 않는 값으로 옮긴 뒤 다시 매긴다.
UPDATE categories SET sort_order = sort_order + 100;
UPDATE categories SET code = 'CREATIVE', name = '창작' WHERE code = 'DESIGN';
UPDATE categories SET code = 'TOOLS', name = '도구' WHERE code = 'PRODUCTIVITY';
UPDATE categories SET is_active = FALSE WHERE code IN ('UTILITY', 'DEV_TOOLS');
UPDATE categories SET sort_order = CASE code
  WHEN 'PLAY' THEN 1
  WHEN 'CREATIVE' THEN 2
  WHEN 'LIFE' THEN 3
  WHEN 'LEARNING' THEN 4
  WHEN 'TOOLS' THEN 5
  WHEN 'ETC' THEN 6
  WHEN 'UTILITY' THEN 7
  WHEN 'DEV_TOOLS' THEN 8
END
WHERE code IN ('PLAY', 'CREATIVE', 'LIFE', 'LEARNING', 'TOOLS', 'ETC', 'UTILITY', 'DEV_TOOLS');

-- 등록 초안의 화면 카테고리 id: prod·util → tools, design → creative, dev → etc. 겹치면 앞선 것만 남긴다.
UPDATE service_registration_drafts d
SET payload = jsonb_set(d.payload, '{cats}', coalesce((
  SELECT jsonb_agg(id ORDER BY first_pos)
  FROM (
    SELECT id, min(pos) AS first_pos
    FROM (
      SELECT CASE e.value
               WHEN 'prod' THEN 'tools'
               WHEN 'util' THEN 'tools'
               WHEN 'design' THEN 'creative'
               WHEN 'dev' THEN 'etc'
               ELSE e.value
             END AS id, e.pos
      FROM jsonb_array_elements_text(d.payload -> 'cats') WITH ORDINALITY AS e(value, pos)
    ) mapped
    GROUP BY id
  ) unique_ids), '[]'::jsonb))
WHERE jsonb_typeof(d.payload -> 'cats') = 'array'
  AND d.payload -> 'cats' ?| ARRAY['prod', 'util', 'design', 'dev'];

-- ============================================================
-- (2) 태그: 서비스당 최대 5개 → 10개
-- ============================================================
ALTER TABLE service_tags DROP CONSTRAINT service_tags_sort_order_check;
ALTER TABLE service_tags ADD CONSTRAINT service_tags_sort_order_check CHECK (sort_order BETWEEN 1 AND 10);

-- ============================================================
-- (3) AI 검색 제거: 하루 사용량에서 AI 검색 기록을 지우고 서비스 등록만 허용한다
-- ============================================================
DELETE FROM daily_usage WHERE usage_type = 'AI_SEARCH';
ALTER TABLE daily_usage DROP CONSTRAINT daily_usage_usage_type_check;
ALTER TABLE daily_usage ADD CONSTRAINT daily_usage_usage_type_check CHECK (usage_type IN ('SERVICE_REGISTRATION'));
