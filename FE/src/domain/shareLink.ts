import type { Service } from "@/api/types";

/**
 * 공유 미리보기에 나오는 값(이름·한 줄 소개·썸네일·아이콘)으로 만든 짧은 버전 값.
 * 메신저는 미리보기를 URL별로 캐시하므로, 이 값이 바뀐 링크는 새 URL로 보고 미리보기를 다시 읽어 간다.
 * 미리보기와 상관없는 수정(설명 등)에는 값이 그대로라 기존 캐시를 계속 쓴다.
 */
export function shareVersion(
  s: Pick<Service, "name" | "tagline" | "thumbImg" | "iconImg">,
): string {
  const source = [s.name, s.tagline, s.thumbImg ?? "", s.iconImg ?? ""].join(
    "\n",
  );
  // FNV-1a 32비트. 보안 용도가 아니라 값이 바뀌었는지만 구분한다
  let hash = 0x811c9dc5;
  for (let i = 0; i < source.length; i++) {
    hash ^= source.charCodeAt(i);
    hash = Math.imul(hash, 0x01000193);
  }
  return (hash >>> 0).toString(36);
}
