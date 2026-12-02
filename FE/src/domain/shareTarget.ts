/** 공유 대상 종류. 내부 분류·리뷰·댓글은 독립 공유 주소가 없다 */
export type ShareTargetType = "service" | "collection" | "profile" | "team";
/** 공유 수단. 주소 유입을 구분하는 ref 값과 1:1 로 대응한다 */
export type ShareMethod = "link" | "qr" | "native_share";

export const SHARE_REF: Record<ShareMethod, string> = {
  link: "share",
  qr: "qr",
  native_share: "native_share",
};

/** ref 값으로 허용하는 목록. 이 외 값은 무시한다 */
export const SHARE_REF_VALUES: readonly string[] = Object.values(SHARE_REF);

/** 기존 상세 주소 뒤에 공유 수단 식별값(ref)만 붙인다. 공유한 사람의 식별값은 넣지 않는다 */
export function shareUrl(
  origin: string,
  path: string,
  method: ShareMethod,
): string {
  const sep = path.includes("?") ? "&" : "?";
  return `${origin}${path}${sep}ref=${SHARE_REF[method]}`;
}

/** 주소의 ref 값이 공유 수단이면 그 값을, 아니면 null 을 돌려준다 */
export function readShareRef(search: string): string | null {
  const value = new URLSearchParams(search).get("ref");
  return value && SHARE_REF_VALUES.includes(value) ? value : null;
}
