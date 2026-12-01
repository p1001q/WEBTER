import type { CategoryId } from "@/api/types";

/** 카테고리별 추천 태그(목록 순서대로 보여 준다). 저장값이라 앞에 #을 붙이지 않는다 */
export const TAG_SUGGESTIONS: Record<CategoryId, readonly string[]> = {
  play: [
    "보드게임",
    "퍼즐",
    "퀴즈",
    "심리테스트",
    "밸런스게임",
    "멀티플레이",
    "힐링",
    "운세",
    "시뮬레이션",
    "랜덤",
  ],
  creative: [
    "디자인",
    "이미지",
    "사진",
    "영상",
    "음악",
    "그림",
    "글쓰기",
    "폰트",
    "색상",
    "콘텐츠제작",
  ],
  life: [
    "여행",
    "맛집",
    "건강",
    "운동",
    "금융",
    "가계부",
    "취미",
    "커뮤니티",
    "SNS",
    "모임",
    "지도",
  ],
  learn: [
    "공부",
    "영어",
    "외국어",
    "자격증",
    "시험",
    "암기",
    "교육",
    "독서",
    "정보",
    "퀴즈",
  ],
  tools: [
    "생산성",
    "일정관리",
    "할일관리",
    "업무",
    "협업",
    "계산기",
    "파일변환",
    "번역",
    "AI",
    "자동화",
  ],
  etc: [
    "개발",
    "코딩",
    "API",
    "테스트",
    "오픈소스",
    "개발자도구",
    "실험",
    "데이터분석",
  ],
};

/** 서버와 같이 대소문자만 다른 태그는 같은 태그로 본다 */
const tagKey = (tag: string) => tag.trim().replace(/^#+/, "").toLowerCase();

/**
 * 고른 카테고리의 추천 태그. 카테고리를 고른 순서대로, 각 목록 순서대로 잇고
 * 겹치는 태그와 이미 추가한 태그는 뺀다. 개수 제한 없이 모두 돌려준다.
 */
export function suggestedTags(
  cats: readonly CategoryId[],
  added: readonly string[],
): string[] {
  const seen = new Set(added.map(tagKey));
  const out: string[] = [];
  for (const cat of cats) {
    for (const tag of TAG_SUGGESTIONS[cat] ?? []) {
      const key = tagKey(tag);
      if (seen.has(key)) continue;
      seen.add(key);
      out.push(tag);
    }
  }
  return out;
}

/**
 * 태그 하나를 더한 목록. 비었거나 이미 있거나 한도가 찼으면 원래 목록을 그대로 돌려준다.
 * 직접 입력과 추천 태그 클릭이 같은 규칙을 쓴다.
 */
export function withTag(
  tags: readonly string[],
  input: string,
  max: number,
): readonly string[] {
  const tag = input.trim().replace(/^#+/, "").trim();
  if (!tag || tags.length >= max) return tags;
  if (tags.some((t) => tagKey(t) === tagKey(tag))) return tags;
  return [...tags, tag];
}
