import type {
  LaunchCheckCategory,
  LaunchCheckDevice,
  LaunchCheckResult,
} from "@/api/real/aiApi";

/** 점수를 색으로 구분하는 기준. Lighthouse 와 같은 90 / 50 경계 */
export type ScoreTone = "good" | "mid" | "bad" | "none";

export const scoreTone = (score: number | null | undefined): ScoreTone =>
  score == null ? "none" : score >= 90 ? "good" : score >= 50 ? "mid" : "bad";

export const DEVICE_LABEL: Record<LaunchCheckDevice, string> = {
  MOBILE: "모바일",
  DESKTOP: "데스크톱",
};

export const CATEGORY_LABEL: Record<LaunchCheckCategory, string> = {
  performance: "성능",
  accessibility: "접근성",
  "best-practices": "권장사항",
  seo: "SEO",
};

export const CATEGORY_ORDER: LaunchCheckCategory[] = [
  "performance",
  "accessibility",
  "best-practices",
  "seo",
];

/** 네 범주 점수를 화면 순서대로 [범주, 이름, 점수] 로 만든다. 측정하지 못한 범주는 점수가 null */
export function scoreRows(
  scores: LaunchCheckResult["scores"],
): [LaunchCheckCategory, string, number | null][] {
  const byCategory: Record<LaunchCheckCategory, number | null> = {
    performance: scores.performance,
    accessibility: scores.accessibility,
    "best-practices": scores.bestPractices,
    seo: scores.seo,
  };
  return CATEGORY_ORDER.map((c) => [c, CATEGORY_LABEL[c], byCategory[c]]);
}

/** 범주별 권장사항 묶음(비어 있는 범주는 뺀다) */
export function groupRecommendations(
  list: LaunchCheckResult["recommendations"],
) {
  return CATEGORY_ORDER.map((category) => ({
    category,
    label: CATEGORY_LABEL[category],
    items: list.filter((r) => r.category === category),
  })).filter((g) => g.items.length > 0);
}

/** `2026. 12. 9. 오전 1:54` 처럼 한국 시간으로 보인다. 읽을 수 없으면 빈 문자열 */
export function measuredAt(iso: string | null | undefined): string {
  if (!iso) return "";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString("ko-KR", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "numeric",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });
}

/** 측정 환경 한 줄: `모바일 · Lighthouse 13.7.0` */
export function environmentLine(r: LaunchCheckResult): string {
  return [
    DEVICE_LABEL[r.device],
    r.lighthouseVersion ? `Lighthouse ${r.lighthouseVersion}` : "",
  ]
    .filter(Boolean)
    .join(" · ");
}
