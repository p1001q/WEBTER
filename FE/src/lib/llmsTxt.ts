import { CATEGORIES } from "@/domain/options";
import { SITE_DESCRIPTION } from "@/lib/shareMetadata";
import { siteHref } from "@/lib/site";

/**
 * 루트 /llms.txt 본문. 소개와 주요 공개 경로만 안내하는 정적 템플릿이다.
 * 서비스 본문·리뷰 전문을 모아 주지 않고, 검색 노출·순위·AI 추천을 보장한다는 문구도 쓰지 않는다.
 * 주소는 환경별 공개 주소(SITE_URL)에서 만든다. SITE_URL 이 없으면 null 이다.
 */
export function llmsTxt(): string | null {
  const link = (label: string, path: string, note: string) =>
    `- [${label}](${siteHref(path)}): ${note}`;
  if (!siteHref("/")) return null;
  return [
    "# WEBTER",
    "",
    `> ${SITE_DESCRIPTION}`,
    "",
    "WEBTER는 개발자가 만든 웹 서비스를 등록하고, 이용자가 설치 없이 발견·이용하며 추천·리뷰·댓글로 반응을 나누는 웹 서비스 모음 플랫폼입니다. 아래는 로그인 없이 볼 수 있는 주요 공개 페이지입니다. 이 문서는 안내용이며 검색 노출이나 추천 여부를 보장하지 않습니다.",
    "",
    "## 탐색",
    "",
    link("홈", "/", "WEBTER 소개와 대표 서비스"),
    link("트렌딩", "/trending", "최근 반응이 많이 늘어난 서비스"),
    link("인기", "/popular", "반응을 많이 받은 서비스"),
    link("최신", "/latest", "최근에 등록된 서비스"),
    ...CATEGORIES.map((c) =>
      link(
        `${c.label} 서비스`,
        `/latest?cat=${c.id}`,
        `${c.label} 용도의 서비스`,
      ),
    ),
    "",
    "## 공개 페이지 형식",
    "",
    "- 서비스 상세: /services/{id}",
    "- 모음터 상세: /collections/{id}",
    "- 개인 프로필: /users/{id}",
    "- 팀 프로필: /teams/{id}",
    "",
    "## 참고",
    "",
    link("사이트맵", "/sitemap.xml", "공개 페이지 목록"),
    link("이용약관", "/terms", "서비스 이용 규칙"),
    link("개인정보 취급 방침", "/privacy", "개인정보 처리 안내"),
    "",
  ].join("\n");
}
