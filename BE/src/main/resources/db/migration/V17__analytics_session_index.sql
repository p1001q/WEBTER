-- 로그인 시 같은 분석 세션의 비회원 기록을 찾을 때 전체 스캔을 피한다.
CREATE INDEX ix_analytics_events_session ON analytics_events (session_id);
