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

/** 캠페인 ID 는 숫자만 받는다(정수 정밀도 안의 15자리까지) */
const CAMPAIGN_ID = /^[1-9][0-9]{0,14}$/;

/**
 * 기존 상세 주소 뒤에 공유 수단 식별값(ref)만 붙인다. 공유한 사람의 식별값은 넣지 않는다.
 * 캠페인 주소로 들어온 사람이 다시 공유하면 처음 발급된 캠페인 ID(cid)를 그대로 이어 붙인다.
 */
export function shareUrl(
  origin: string,
  path: string,
  method: ShareMethod,
  campaignId?: number | null,
): string {
  const sep = path.includes("?") ? "&" : "?";
  const cid =
    campaignId != null && CAMPAIGN_ID.test(String(campaignId))
      ? `&cid=${campaignId}`
      : "";
  return `${origin}${path}${sep}ref=${SHARE_REF[method]}${cid}`;
}

/** 주소의 ref 값이 공유 수단이면 그 값을, 아니면 null 을 돌려준다 */
export function readShareRef(search: string): string | null {
  const value = new URLSearchParams(search).get("ref");
  return value && SHARE_REF_VALUES.includes(value) ? value : null;
}

/**
 * 캠페인 주소(`?ref=share|qr|native_share&cid=ID`)로 들어왔는지 읽는다. 경로는 ref 가 qr 이면 qr, 그 외 공유 수단이면 link 다.
 * 유효한 ref 없이 cid 만 있으면 무시한다. 이 값은 서버가 캠페인 상태·대상 일치를 다시 검증하며 URL 자체로는 아무것도 증명하지 않는다.
 */
export function readCampaignRef(
  search: string,
): { id: number; path: "link" | "qr" } | null {
  const ref = readShareRef(search);
  const cid = new URLSearchParams(search).get("cid");
  if (!ref || !cid || !CAMPAIGN_ID.test(cid)) return null;
  return { id: Number(cid), path: ref === SHARE_REF.qr ? "qr" : "link" };
}
