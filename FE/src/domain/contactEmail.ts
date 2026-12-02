/** 프로필 연락 이메일(선택). 로그인 계정 이메일과 별개이며 서버 검증(ContactEmails)과 같은 규칙이다. */
export const CONTACT_EMAIL_MAX = 254;
export const CONTACT_EMAIL_LOCAL_MAX = 64;

/** 도메인 선택칸의 목록. 목록에 없으면 직접 입력한다 */
export const CONTACT_EMAIL_DOMAINS = [
  "gmail.com",
  "naver.com",
  "daum.net",
  "kakao.com",
  "hanmail.net",
] as const;

const LOCAL = /^[A-Za-z0-9._%+-]+$/;
const LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?";
const DOMAIN = new RegExp(`^(?:${LABEL}\\.)+[A-Za-z]{2,}$`);

/** 앞뒤 공백을 지운 주소. 비어 있으면 null(저장하지 않음) */
export const normalizeContactEmail = (value: string | null | undefined) =>
  value?.trim() || null;

/** 형식 오류 안내. 비어 있거나 올바르면 null */
export function contactEmailCheck(value: string): string | null {
  const email = value.trim();
  if (!email) return null;
  if (email.length > CONTACT_EMAIL_MAX)
    return `이메일은 전체 ${CONTACT_EMAIL_MAX}자까지 입력할 수 있어요.`;
  const at = email.lastIndexOf("@");
  const local = at < 0 ? email : email.slice(0, at);
  const domain = at < 0 ? "" : email.slice(at + 1);
  if (!local) return "이메일 앞부분을 입력해 주세요.";
  if (local.length > CONTACT_EMAIL_LOCAL_MAX)
    return `이메일 앞부분은 ${CONTACT_EMAIL_LOCAL_MAX}자까지 입력할 수 있어요.`;
  if (!LOCAL.test(local))
    return "이메일 앞부분에는 영문·숫자와 . _ % + - 만 쓸 수 있어요.";
  if (!domain) return "도메인을 입력해 주세요.";
  if (!DOMAIN.test(domain))
    return "도메인 형식이 올바르지 않아요. 예: example.com";
  return null;
}

export type ContactEmailDraft = {
  local: string;
  /** 목록의 도메인 또는 "custom"(직접 입력) */
  domain: string;
  customDomain: string;
};

/**
 * 저장된 주소를 입력칸 값으로 나눈다. 목록에 없는 도메인은 직접 입력칸에 넣는다.
 * 대소문자는 바꾸지 않는다. 목록 도메인과 대소문자만 달라도(GMAIL.COM) 입력한 원문을 직접 입력칸에 그대로 둔다.
 * 대소문자는 바꾸지 않는다: 목록 도메인과 대소문자만 달라도(GMAIL.COM) 입력한 원문을 직접 입력칸에 그대로 둔다.
 */
export function splitContactEmail(
  email: string | null | undefined,
): ContactEmailDraft {
  const value = email?.trim() ?? "";
  const at = value.lastIndexOf("@");
  if (at < 0)
    return { local: value, domain: CONTACT_EMAIL_DOMAINS[0], customDomain: "" };
  const local = value.slice(0, at);
  const domain = value.slice(at + 1);
  const preset = CONTACT_EMAIL_DOMAINS.find((d) => d === domain);
  return preset
    ? { local, domain: preset, customDomain: "" }
    : { local, domain: "custom", customDomain: domain };
}

/** 입력칸 값을 주소 하나로 합친다. 앞부분과 직접 입력 도메인이 모두 비어 있으면 빈 문자열 */
export function joinContactEmail({
  local,
  domain,
  customDomain,
}: ContactEmailDraft): string {
  const name = local.trim();
  const host = (domain === "custom" ? customDomain : domain).trim();
  if (!name && (domain !== "custom" || !host)) return "";
  return `${name}@${host}`;
}
