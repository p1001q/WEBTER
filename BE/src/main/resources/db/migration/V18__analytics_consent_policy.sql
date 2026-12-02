-- 가입 때 약관·방침과 함께 받는 자체 상세 분석(선택) 동의 문서와 개인정보 처리방침 새 버전.
-- 기존 버전(draft-1)은 동의 기록이 참조하므로 그대로 두고 새 버전을 추가한다. 가장 최근 버전이 현재 문서다.
ALTER TABLE policy_documents DROP CONSTRAINT policy_documents_document_type_check;
ALTER TABLE policy_documents ADD CONSTRAINT policy_documents_document_type_check
  CHECK (document_type IN ('TERMS','PRIVACY','AGE_CONFIRMATION','SERVICE_REGISTRATION','ANALYTICS_OPTIONAL'));

INSERT INTO policy_documents (document_type, version, title, content) VALUES
('ANALYTICS_OPTIONAL', 'draft-1', '자체 상세 분석 동의(선택)', $doc$
> 초안(임시)입니다. 최종 문구는 법적 검토 후 확정합니다.

WEBTER가 제작자에게 서비스·모음터·프로필의 성과를 보여 주기 위한 상세 분석에 이용 정보를 사용하는 것에 대한 **선택** 동의입니다. 동의하지 않아도 WEBTER의 모든 기능을 그대로 이용할 수 있습니다.

## 수집하는 정보

- 이 브라우저를 구분하는 임의의 방문자 식별값(13개월 뒤 새로 만듭니다)과 분석 세션
- 서비스 카드 노출, 서비스·모음터·프로필·팀 방문, 공유 링크·QR로 들어온 방문, 활성 화면 표시 시간, 프로필 링크 클릭
- 이메일, 검색어, 입력한 글, 마우스 움직임, 화면 녹화는 수집하지 않습니다.

## 이용 목적과 보관

- 제작자에게 방문자 수·유입·공유 성과를 집계해 보여 주는 데 사용합니다. 개별 방문자의 행동 기록은 제작자에게 제공하지 않습니다.
- 원본 이벤트는 최대 13개월, 비식별 집계는 최대 5년 보관하며 그 전이라도 목적이 끝나거나 철회하면 먼저 삭제합니다.

## 철회

계정 설정에서 언제든 철회할 수 있습니다. 철회하면 새 정보 수집이 멈추고, 회원에게 연결된 분석 기록은 식별 정보를 지워 익명으로 남깁니다.

## 외부 운영 분석과의 구분

Google Analytics·Microsoft Clarity 같은 외부 운영 분석은 이 동의와 별개로, 사이트에서 따로 허용 여부를 묻습니다.
$doc$);

-- 개인정보 처리방침 draft-2: 연락 이메일·자체 상세 분석·외부 운영 분석 항목 추가, AI 자연어 검색 문구 삭제
INSERT INTO policy_documents (document_type, version, title, content)
SELECT 'PRIVACY', 'draft-2', title,
  replace(
    replace(
      replace(content,
        $a$| 약관 동의 기록 | 동의 시각과 동의한 약관 버전 |$a$,
        $b$| 연락 이메일 | 회원이 공개하기로 선택한 연락용 이메일(로그인 이메일과 별개) |
| 약관 동의 기록 | 동의 시각과 동의한 약관 버전 |
| 자체 상세 분석 정보(선택 동의) | 임의 방문자 식별값, 분석 세션, 서비스 노출·방문·공유 유입·활성 화면 표시 시간 |
| 외부 운영 분석(선택 동의) | Google Analytics·Microsoft Clarity가 수집하는 이용 정보(사이트의 별도 허용 선택 시에만) |$b$),
      $a$- AI 자연어 검색을 도입하는 경우 검색어가 외부 AI 서비스로 전달될 수 있으며, 도입할 때 이 방침에 반영합니다.
$a$,
      $b$- 외부 운영 분석(Google Analytics·Microsoft Clarity)은 사이트에서 따로 허용한 경우에만 이용 정보가 해당 사업자에게 전달됩니다. 허용하지 않아도 모든 기능을 이용할 수 있고, 언제든 철회할 수 있습니다.
$b$),
    $a$- 비회원 IP 해시와 이용 기록의 구체적인 보유 기간은 법적 확인 후 정합니다.$a$,
    $b$- 자체 상세 분석 원본은 최대 13개월, 비식별 집계는 최대 5년 보관하고 동의를 철회하면 연결된 식별 정보를 지웁니다. 모음터 이동 상세 기록은 90일 보관합니다.
- 비회원 IP 해시와 그 밖의 이용 기록의 구체적인 보유 기간은 법적 확인 후 정합니다.$b$)
FROM policy_documents WHERE document_type = 'PRIVACY' AND version = 'draft-1';
