-- 소통터 게시글은 하루 개수 한도 대신 회원별 등록 간격(도배 방지)으로 제한한다. 마지막 등록 시각만 둔다.
CREATE TABLE community_post_cooldown (
  user_id UUID PRIMARY KEY REFERENCES users (user_id) ON DELETE CASCADE,
  last_posted_at TIMESTAMPTZ NOT NULL
);
COMMENT ON TABLE community_post_cooldown IS '회원별 마지막 게시글 등록 시각(등록 간격 제한). 글을 지워도 줄지 않는다';
