-- AUD-02/AUD-05: 중복 제거 UV 집계 구조, 수집 범위 표시, 공식 성과 보존 구조. 기존 데이터는 변경하지 않는다.

-- 분석 사실 뷰: 상세 분석 원본(제외 건 제외)과 공식 VIEW/LAUNCH 연결을 같은 행위자·세션 기준으로 묶는다.
CREATE VIEW analytics_facts AS
SELECT e.occurred_at, e.target_type, e.target_id, e.event_type AS metric, e.entry_source,
       coalesce(e.user_id::text, e.visitor_key, e.session_id) AS actor, e.session_id, e.duration_ms
FROM analytics_events e WHERE NOT e.excluded
UNION ALL
SELECT c.occurred_at, 'SERVICE', c.service_id::text,
       CASE c.event_type WHEN 'VIEW' THEN 'service_detail_visit' ELSE 'service_launch' END, c.entry_source,
       coalesce(c.user_id::text, c.visitor_key, c.session_id), c.session_id, NULL
FROM service_event_contexts c;

-- 고정 기간(일·주·월·년, KST) 전체 중복 제거 집계. 일별 값을 더해 만들지 않고 원본에서 직접 센다. 원본 파기 전에 닫는다.
CREATE TABLE analytics_period_uv (
  period_type VARCHAR(5) NOT NULL,
  period_start DATE NOT NULL,
  target_type VARCHAR(12) NOT NULL,
  target_id VARCHAR(40) NOT NULL,
  metric VARCHAR(40) NOT NULL,
  visitors BIGINT NOT NULL,
  sessions BIGINT NOT NULL,
  events BIGINT NOT NULL,
  computed_at TIMESTAMPTZ DEFAULT now() NOT NULL,
  PRIMARY KEY (period_type, period_start, target_type, target_id, metric),
  CHECK (period_type IN ('DAY','WEEK','MONTH','YEAR'))
);
CREATE INDEX ix_analytics_period_uv_target ON analytics_period_uv (target_type, target_id, period_type, period_start);
COMMENT ON TABLE analytics_period_uv IS '고정 기간 전체 중복 제거 방문자·세션 수. 기간이 끝난 뒤 analytics_period_closed에 닫힘 표시. 5년 보관';

CREATE TABLE analytics_period_closed (
  period_type VARCHAR(5) NOT NULL,
  period_start DATE NOT NULL,
  closed_at TIMESTAMPTZ DEFAULT now() NOT NULL,
  PRIMARY KEY (period_type, period_start),
  CHECK (period_type IN ('DAY','WEEK','MONTH','YEAR'))
);

-- 수집이 켜져 있던 날. 행이 없는 지난 날은 미수집, 행이 있고 집계가 끝나지 않은 날은 집계 중, 집계가 끝난 날은 실제 값(0 포함)이다.
CREATE TABLE analytics_coverage_days (
  day DATE NOT NULL PRIMARY KEY,
  first_ingest_at TIMESTAMPTZ DEFAULT now() NOT NULL,
  aggregated_at TIMESTAMPTZ
);

-- 공식 VIEW/LAUNCH 일별 가산 집계(원본 파기 전 롤업). 5년 보관.
CREATE TABLE service_event_daily (
  service_id BIGINT NOT NULL,
  day DATE NOT NULL,
  event_type VARCHAR(10) NOT NULL,
  counted_events BIGINT NOT NULL,
  excluded_events BIGINT NOT NULL,
  PRIMARY KEY (service_id, day, event_type),
  CHECK (event_type IN ('VIEW','LAUNCH')),
  FOREIGN KEY (service_id) REFERENCES services (service_id) ON DELETE CASCADE
);

-- 공식 누적 성과. service_events 원본을 파기하기 전에 이 표로 옮긴 뒤에만 지우며, 서비스가 삭제될 때만 함께 사라진다.
-- 조회·이용하기 누적 수와 인기 점수(전체 기간)는 이 표와 남은 원본의 합으로 계산한다.
CREATE TABLE service_event_archive (
  service_id BIGINT NOT NULL,
  event_type VARCHAR(10) NOT NULL,
  counted_total BIGINT DEFAULT 0 NOT NULL,
  excluded_total BIGINT DEFAULT 0 NOT NULL,
  archived_through TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (service_id, event_type),
  CHECK (event_type IN ('VIEW','LAUNCH')),
  FOREIGN KEY (service_id) REFERENCES services (service_id) ON DELETE CASCADE
);
COMMENT ON TABLE service_event_archive IS '파기된 service_events 원본의 공식 누적 수. 5년 집계 만료와 무관하게 유지';
