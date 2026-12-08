-- 가입 기준을 만 18세 이상으로 올린 뒤 AI 기능(등록 자동 채우기·누비 대화)을 모든 회원에게 연다.
-- 운영진은 "AI·진단" 화면에서 언제든 끄거나 허용 계정만 쓰게 되돌릴 수 있다. 회원별 일일 한도와 월 예산은 그대로 적용된다.
UPDATE ai_settings SET ai_enabled = TRUE, allowlist_only = FALSE, updated_at = now() WHERE settings_id = 1;
