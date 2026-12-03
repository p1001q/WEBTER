-- P1-11 검색 유입 분류: 분석 이벤트의 유입 출처를 확인된 목록으로 제한한다(일반 검색·AI 검색·SNS·내부 화면·직접·기타 외부).
-- 목록은 FE ownAnalytics.ts와 BE SourceCatalog와 같아야 한다. 기존 행은 검사하지 않아(NOT VALID) 데이터를 바꾸거나 막지 않고 새 행부터 적용한다.
ALTER TABLE analytics_events ADD CONSTRAINT ck_analytics_events_entry_source CHECK (entry_source IN (
  'direct','home','trending','popular','latest','category','search','collection','profile','team','similar','saved',
  'google','naver','bing','daum','duckduckgo','chatgpt','perplexity','gemini','claude','copilot',
  'instagram','youtube','x','messenger','external')) NOT VALID;
ALTER TABLE analytics_events ADD CONSTRAINT ck_analytics_events_previous_source CHECK (previous_source IN (
  'direct','home','trending','popular','latest','category','search','collection','profile','team','similar','saved',
  'google','naver','bing','daum','duckduckgo','chatgpt','perplexity','gemini','claude','copilot',
  'instagram','youtube','x','messenger','external')) NOT VALID;
