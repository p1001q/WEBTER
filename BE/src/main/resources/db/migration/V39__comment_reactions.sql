-- 댓글·답글 추천. 회원당 댓글 하나에 하나만 갖는다(다시 누르면 취소). 서비스 평가·리뷰 추천과는 별개다.
CREATE TABLE comment_reactions (
  comment_id BIGINT NOT NULL REFERENCES service_comments (comment_id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
  PRIMARY KEY (comment_id, user_id)
);
CREATE INDEX comment_reactions_user_idx ON comment_reactions (user_id);
COMMENT ON TABLE comment_reactions IS '댓글·답글 추천(회원당 댓글 하나에 하나)';
COMMENT ON COLUMN comment_reactions.comment_id IS '추천 대상 댓글 ID';
COMMENT ON COLUMN comment_reactions.user_id IS '추천한 회원 ID';
