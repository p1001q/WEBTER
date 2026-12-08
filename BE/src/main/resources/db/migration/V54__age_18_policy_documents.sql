-- 가입 연령 기준을 만 14세에서 만 18세로 올린다. 외부 AI 공급자(Gemini) 약관이 18세 미만이 접근할 가능성이 큰 서비스에서의 사용을 금지하기 때문이다.
-- 현재 버전은 문서 종류별 가장 큰 ID이므로 새 버전을 추가하면 이후 가입부터 새 문구가 적용된다. 기존 동의 기록은 그대로 둔다.
INSERT INTO policy_documents (document_type, version, title, content)
SELECT 'TERMS', 'draft-3', title,
  replace(content, '만 14세 이상이어야 합니다.', '만 18세 이상이어야 합니다. 만 18세 미만은 회원으로 가입하거나 서비스를 이용할 수 없습니다.')
FROM policy_documents WHERE document_type = 'TERMS' ORDER BY policy_document_id DESC LIMIT 1;

INSERT INTO policy_documents (document_type, version, title, content)
SELECT 'PRIVACY', 'draft-3', title,
  replace(replace(replace(content, '## 8. 아동의 개인정보', '## 8. 미성년자의 개인정보'),
          '만 14세 미만은 회원으로 가입할 수 없습니다.', '만 18세 미만은 회원으로 가입할 수 없으며, 미성년자의 개인정보는 수집하지 않습니다.'),
          '허용하지 않아도 모든 기능을 이용할 수 있고, 언제든 철회할 수 있습니다.',
          '허용하지 않아도 모든 기능을 이용할 수 있고, 언제든 철회할 수 있습니다.
- AI 등록 자동 채우기와 누비 대화를 이용하면 입력한 URL·자료·메시지가 답변 생성을 위해 외부 AI 서비스(Google Gemini)로 전달됩니다. WEBTER는 누비 대화 원문을 서버에 저장하지 않습니다.')
FROM policy_documents WHERE document_type = 'PRIVACY' ORDER BY policy_document_id DESC LIMIT 1;

INSERT INTO policy_documents (document_type, version, title, content) VALUES
('AGE_CONFIRMATION', 'draft-2', '만 18세 이상 확인', $doc$
만 18세 이상입니다. 만 18세 미만은 WEBTER 회원으로 가입하거나 이용할 수 없습니다.
$doc$);
