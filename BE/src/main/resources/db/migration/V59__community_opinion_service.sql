-- 소통터 의견에 서비스를 첨부할 수 있다(선택). 첨부한 서비스가 삭제되면 의견은 남고 첨부만 비워진다.
ALTER TABLE community_opinions
  ADD COLUMN service_id BIGINT REFERENCES services (service_id) ON DELETE SET NULL;
COMMENT ON COLUMN community_opinions.service_id IS '의견에 첨부한 서비스(선택)';
CREATE INDEX ix_community_opinions_service ON community_opinions (service_id) WHERE service_id IS NOT NULL;
