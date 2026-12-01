import type { LinkKind } from "@/api/types";
import { LINK_LABEL } from "./options";

/** 프로필 링크의 저장 한도. https:// 를 보완한 주소를 기준으로 센다. */
export const PROFILE_LINK_MAX = 300;

/**
 * 앞뒤 공백은 ASCII 공백(스페이스·탭·개행)만 지운다. NBSP 같은 유니코드 공백은 지우지 않고 형식 오류로 본다
 * (서버 검증과 같은 규칙이다. 입력칸이 비었는지도 이 함수로 판단한다).
 */
export const trimLink = (v: string) =>
  v.replace(/^[ \t\r\n]+|[ \t\r\n]+$/g, "");

/** 주소로 쓸 수 없는 문자: 제어문자·모든 공백, 그리고 서버(java.net.URI)가 거절하는 문자 */
const ILLEGAL_CHARS =
  /[\u0000-\u0020\u007f-\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\\"<>^`{|}]/;

export const normalizeLink = (url: string) => {
  const t = trimLink(url);
  return /^[a-zA-Z][a-zA-Z0-9+.-]*:\/\//.test(t) ? t : `https://${t}`;
};

const LINK_RULES: Record<
  LinkKind,
  { host: RegExp; path?: RegExp; example: string }
> = {
  github: {
    host: /^(www\.)?github\.com$/,
    path: /^\/[A-Za-z0-9-]+(\/|$)/,
    example: "github.com/아이디",
  },
  instagram: {
    host: /^(www\.)?instagram\.com$/,
    path: /^\/[\w.]+(\/|$)/,
    example: "instagram.com/아이디",
  },
  velog: {
    host: /^(www\.)?velog\.io$/,
    path: /^\/@[\w.-]+(\/|$)/,
    example: "velog.io/@아이디/posts",
  },
  notion: {
    host: /^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.notion\.site$/,
    example: "workspace.notion.site/페이지",
  },
  naver_blog: {
    host: /^blog\.naver\.com$/,
    path: /^\/[A-Za-z0-9_-]+\/?$/,
    example: "blog.naver.com/아이디",
  },
  tistory: {
    host: /^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.tistory\.com$/,
    example: "아이디.tistory.com",
  },
};

export function linkCheck(kind: LinkKind, value: string): string | null {
  const text = trimLink(value);
  if (!text) return null;
  const address = normalizeLink(text);
  if (address.length > PROFILE_LINK_MAX)
    return `주소는 https:// 를 포함해 ${PROFILE_LINK_MAX}자까지 입력할 수 있어요.`;
  const rule = LINK_RULES[kind];
  const format = `올바른 주소 형식이 아니에요. 예: ${rule.example}`;
  if (
    !/^https?:\/\/[a-z0-9.-]+(?::[0-9]+)?(?:[/?#]|$)/i.test(address) ||
    ILLEGAL_CHARS.test(address) ||
    // 퍼센트 인코딩은 %와 16진수 두 자리만, 조각(#)은 하나만
    /%(?![0-9A-Fa-f]{2})/.test(address) ||
    address.indexOf("#") !== address.lastIndexOf("#")
  )
    return format;
  // 경로의 점 세그먼트(. ..)는 주소를 다른 경로로 바꾸므로 거절한다. %2e 같은 인코딩과 %252e 같은 이중 인코딩도
  // 최대 5번 풀어 보고, / 와 \\ 로 나눈 구간을 검사한다. 경로의 대괄호도 거절한다
  let path = /^https?:\/\/[^/?#]*([^?#]*)/i.exec(address)?.[1] ?? "";
  if (/[[\]]/.test(path)) return format;
  for (let depth = 0; depth <= 5; depth++) {
    if (path.split(/[/\\]/).some((seg) => seg === "." || seg === ".."))
      return format;
    path = path.replace(/%([0-9a-f]{2})/gi, (_, h: string) =>
      String.fromCharCode(parseInt(h, 16)),
    );
  }
  let url: URL;
  try {
    url = new URL(address);
  } catch {
    return format;
  }
  if (url.username || url.password || url.port) return format;
  if (
    !rule.host.test(url.hostname) ||
    (rule.path && !rule.path.test(url.pathname))
  )
    return `${LINK_LABEL[kind]} 주소만 입력할 수 있어요. 예: ${rule.example}`;
  return null;
}

type StoredLink = { kind: string; url: string };
const replacementKinds = ["notion", "naver_blog", "tistory"] as const;

/** 이전 블로그·포트폴리오 주소가 새 플랫폼 규칙에 맞으면 같은 주소로 이어 준다. */
export function mapProfileLinks(links: StoredLink[]): [LinkKind, string][] {
  const active = new Map<LinkKind, string>();
  for (const { kind, url } of links) {
    if (
      Object.hasOwn(LINK_RULES, kind) &&
      trimLink(url) &&
      !linkCheck(kind as LinkKind, url)
    )
      active.set(kind as LinkKind, url);
  }
  for (const { kind, url } of links) {
    if ((kind !== "blog" && kind !== "portfolio") || !trimLink(url)) continue;
    const replacement = replacementKinds.find(
      (candidate) => !linkCheck(candidate, url),
    );
    if (replacement && !active.has(replacement)) active.set(replacement, url);
  }
  return [...active];
}
