-- P1-5 모음터 저장(정책 Q061~073). 서비스 저장·모음터 좋아요와 별개 관계다.
CREATE TABLE collection_saves (
  collection_id BIGINT NOT NULL,
  user_id UUID NOT NULL,
  created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
  PRIMARY KEY (collection_id, user_id),
  FOREIGN KEY (collection_id) REFERENCES collections (collection_id) ON DELETE CASCADE,
  FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
);
CREATE INDEX ix_collection_saves_user ON collection_saves (user_id, created_at DESC);
COMMENT ON TABLE collection_saves IS '모음터 저장. 비공개 전환 때도 관계를 유지하고 삭제 때 함께 지운다. 공식 저장 수는 조회 시 자격을 판정한다';
