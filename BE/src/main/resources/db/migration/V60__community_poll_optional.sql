-- To.사용자(개발자 게시판) 글의 "써보고 싶나요?" 투표를 글마다 선택으로 붙인다. 기존 글은 모두 켜진 상태로 둔다.
ALTER TABLE community_posts ADD COLUMN poll_enabled BOOLEAN NOT NULL DEFAULT TRUE;
COMMENT ON COLUMN community_posts.poll_enabled IS '사용 의향 투표를 붙였는지(개발자 게시판만 의미 있음)';
