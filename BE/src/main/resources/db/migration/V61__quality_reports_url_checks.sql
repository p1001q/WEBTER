-- 서비스 등록 전 Launch Check: 아직 서비스가 없는 주소를 회원이 직접 측정한 결과도 같은 표에 남긴다(service_id 없음).
ALTER TABLE service_quality_reports ALTER COLUMN service_id DROP NOT NULL;
CREATE INDEX ix_quality_reports_member_url ON service_quality_reports (requested_by, device, measured_at DESC) WHERE service_id IS NULL;
