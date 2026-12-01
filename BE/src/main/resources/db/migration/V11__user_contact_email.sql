-- 프로필에 공개하는 연락 이메일(선택). 로그인 계정 이메일(email)과 별개이며 기존 회원은 비어 있다.
ALTER TABLE users ADD COLUMN contact_email VARCHAR(254);

COMMENT ON COLUMN users.contact_email IS '공개 연락 이메일';
