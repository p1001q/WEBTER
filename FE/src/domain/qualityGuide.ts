import type { QualityDevice, QualityScores } from "@/api/real/qualityApi";

/** 네 점수가 무엇을 뜻하는지. 비전문가도 이해할 수 있게 쉬운 말로 적는다 */
export const SCORE_GUIDE = [
  {
    key: "performance",
    label: "성능",
    meaning: "페이지가 얼마나 빨리 뜨고, 누르면 바로 반응하는지 봐요.",
    low: "이미지가 크거나 스크립트가 무거우면 점수가 낮아져요.",
  },
  {
    key: "accessibility",
    label: "접근성",
    meaning:
      "시력·청력이 약하거나 스크린 리더를 쓰는 사람도 쓸 수 있는지 봐요.",
    low: "글자와 배경 대비가 약하거나 이미지에 설명(alt)이 없으면 낮아져요.",
  },
  {
    key: "bestPractices",
    label: "권장사항",
    meaning: "https 사용, 오류 없는 코드 같은 웹 모범 사례를 지키는지 봐요.",
    low: "보안이 약하거나 콘솔 오류가 나면 낮아져요.",
  },
  {
    key: "seo",
    label: "SEO",
    meaning:
      "검색 엔진이 페이지를 잘 이해하고 검색 결과에 보여 줄 수 있는지 봐요.",
    low: "제목·설명 태그가 없거나 검색 엔진이 읽지 못하게 막아 두면 낮아져요.",
  },
] as const;

export type ScoreKey = (typeof SCORE_GUIDE)[number]["key"];

/** 90 이상 좋음, 50~89 개선 필요, 50 미만 나쁨(Lighthouse 기준). 점수가 없으면 null */
export function scoreGrade(v: number | null): "good" | "fair" | "bad" | null {
  return v == null ? null : v >= 90 ? "good" : v >= 50 ? "fair" : "bad";
}

export const GRADE_TEXT = {
  good: "좋아요",
  fair: "개선이 필요해요",
  bad: "많이 부족해요",
} as const;

/**
 * 점수만으로 만드는 고정 점검 프롬프트. 사용자가 자기 AI(ChatGPT·Claude·Gemini 등)에 붙여 넣으면
 * 점수가 낮은 항목의 원인과 수정 방법을 점검해 준다. 측정하지 못한 점수는 "측정 안 됨"으로 적는다.
 */
export function buildQualityPrompt(input: {
  url: string;
  device: QualityDevice;
  scores: QualityScores;
  measuredAt: string;
}): string {
  const s = input.scores;
  const n = (v: number | null) => (v == null ? "측정 안 됨" : `${v}점`);
  const device = input.device === "MOBILE" ? "모바일" : "데스크톱";
  return [
    "아래는 내 웹 서비스를 Google PageSpeed Insights(Lighthouse)로 측정한 점수야. 점수가 낮은 이유를 점검해서 어디가 문제인지 알려 줘.",
    "",
    `- 서비스 주소: ${input.url}`,
    `- 측정 조건: ${device}, ${input.measuredAt.slice(0, 10)}`,
    `- 점수(100점 만점): 성능 ${n(s.performance)} / 접근성 ${n(s.accessibility)} / 권장사항 ${n(s.bestPractices)} / SEO ${n(s.seo)}`,
    "",
    "요청:",
    "1. 90점 미만인 항목부터, 점수가 낮을 가능성이 큰 원인을 우선순위로 정리해 줘.",
    "2. 각 원인마다 내가 직접 확인하는 방법과 고치는 방법(가능하면 코드 예시)을 알려 줘.",
    "3. 가장 먼저 고치면 효과가 큰 3가지를 골라 줘.",
    "4. 확실하지 않은 부분은 추측하지 말고, 필요한 정보(소스 코드 일부, 네트워크 탭 결과 등)를 말해 줘.",
  ].join("\n");
}
