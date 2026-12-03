import type { Metadata } from "next";

/** 검색 결과·공유 미리보기에 쓰는 브랜드. UI 문구의 '웹터'와 별개로 SEO 표기는 영문 대문자로 통일한다 */
export const SEO_BRAND = "WEBTER";

/**
 * 운영 origin 에서만 색인을 허용한다. Preview·개발·QA(SITE_NOINDEX=true)·환경 미확인은 모두 막는다.
 * robots.txt·sitemap·metadata 가 같은 판정을 쓴다.
 */
export function indexingAllowed(env: NodeJS.ProcessEnv = process.env): boolean {
  return (
    env.SITE_NOINDEX !== "true" && env.NEXT_PUBLIC_VERCEL_ENV === "production"
  );
}

/**
 * 페이지 robots 메타. 색인 대상이 아니거나 운영 환경이 아니면 noindex 이다.
 * noindex 페이지도 검색봇이 이 값을 읽어야 하므로 robots.txt 로는 막지 않는다. 링크는 따라가도 된다.
 */
export function robotsMeta(index: boolean): NonNullable<Metadata["robots"]> {
  return index && indexingAllowed()
    ? { index: true, follow: true }
    : { index: false, follow: true };
}

/** 색인에서 제외할 공개 페이지의 메타데이터 */
export const noindexMetadata = (title?: string): Metadata => ({
  ...(title ? { title: seoTitle(title) } : {}),
  robots: robotsMeta(false),
});

/**
 * 페이지 제목. 루트 레이아웃의 템플릿(`%s | WEBTER`)이 브랜드를 붙이므로,
 * 제목에 이미 WEBTER 가 들어 있으면 접미사가 겹치지 않도록 그대로(absolute) 쓴다.
 */
export function seoTitle(title: string): NonNullable<Metadata["title"]> {
  const clean = title.replace(/\s+/g, " ").trim();
  return /webter/i.test(clean) ? { absolute: clean } : clean;
}

/** 메타 설명: 공백을 정리하고 길면 자른다. 비면 대체 문구를 쓴다 */
export function seoDescription(
  text: string | null | undefined,
  fallback: string,
  max = 160,
): string {
  const clean = (text ?? "").replace(/\s+/g, " ").trim();
  if (!clean) return fallback;
  return clean.length > max ? `${clean.slice(0, max - 1).trimEnd()}…` : clean;
}

/**
 * JSON-LD 를 `<script>` 안에 넣을 문자열로 만든다. 사용자 입력에 `</script>`·`<!--` 가 있어도
 * 스크립트가 끝나거나 HTML 로 해석되지 않도록 `<`·`>`·`&`·줄 구분 문자를 유니코드 이스케이프한다.
 */
export function serializeJsonLd(data: unknown): string {
  return JSON.stringify(data)
    .replace(/</g, "\\u003c")
    .replace(/>/g, "\\u003e")
    .replace(/&/g, "\\u0026")
    .replaceAll("\u2028", "\\u2028")
    .replaceAll("\u2029", "\\u2029");
}
