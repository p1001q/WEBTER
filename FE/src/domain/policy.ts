/* 정책 수치 · 표현 설정. 상수화는 정책 확정을 뜻하지 않는다(출처·구분은 주석 참조). */

export const DEPARTED_MEMBER_NAME = "떠나간 주인장";

export const POLICY = {
  trendingDays: 3, // 정책서 5.5 급상승 최근 3일 — 확정
  popularPeriods: ["w", "m", "all"] as const,
  popularDefault: "m" as "w" | "m" | "all", // 주간/월간/전체, 기본 월간
  reportThreshold: 3, // 정책서 8 자동 임시 비공개 — 제안값
  dailyRegisterLimit: 5, // 정책서 4.7 — 확정: 회원당 하루 5개, 서버 제한과 동일
  maxCategories: 3, // 정책서 4.8 — 제안값
  maxProfileLinks: 6, // 정책서 2.2 외부 링크 최대 6개 — 확정, 서버 제한과 동일
  maxTags: 10, // 정책서 4.1 — 확정: 서버 제한과 동일
  maxPreviewImages: 8, // 정책서 4.4 — 확정
  imageMaxMB: 5, // 정책서 4.4 — 확정: 서버가 받는 한도(줄인 파일 기준)
  imageSelectMaxMB: 20, // 고를 수 있는 원본 한도. 올리기 전에 브라우저에서 줄인다(제안값)
  imageTypes: ["image/jpeg", "image/png", "image/webp"],
  iconMinPx: 512, // 정책서 4.4 권장 — 확정(권장)
  reviewMinForGrade: 5, // 정책서 6.3 — 확정
  gradeBigN: 20, // 정책서 6.3 20개 기준 — 제안값
  scoreWeights: { click: 1, recommend: 3, save: 5 },
  idMax: 30, // 정책서 2.1 — 확정(참고 규칙), 세부 미정
  idMin: 3,
  handleChangeMax: 2, // 인스타그램 방식 따라 하기 — 제안값: 14일 안에 2번까지 바꿀 수 있다
  handleChangeDays: 14,
  nickMin: 1, // 정책서 2.1 닉네임 — 확정: 최소 1글자
  nickMax: 9, // 공백 포함 실제 글자 수. 한글·영문·숫자·공백을 각각 1글자로 센다
  replyPerReview: 1, // 정책서 6.2 — 제안값
  reflectionBodyMax: 10000, // 일지 본문 글자 수 — 서버 검증과 같다
} as const;

/* 표현 설정 — 화면 제안값(정책 아님) */
export const DISPLAY = {
  homeSections: ["trending", "popular", "latest"] as const, // 정책서 5.2 미정 → 제안 구성
  homeCount: 3,
  defaultCols: 3,
  demoToday: "2026-10-22",
  urlCheckDelay: 700, // 목업 접속 검사 지연(ms) — 결정적
  stopCanRateNew: false, // 운영 중지 서비스의 신규 리뷰 평가: 미설정만
} as const;
