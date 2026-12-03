import { API_SERVER_BASE } from "@/api/auth/config";
import { CATEGORIES } from "@/domain/options";
import { siteHref } from "@/lib/site";

/** 한 사이트맵 파일에 담는 최대 항목 수(프로토콜 상한 50,000 이하, 백엔드 한 페이지 상한과 같다) */
export const SITEMAP_CHUNK = 5000;

/** 사이트맵 데이터 캐시(초). 신규·수정·삭제·공개 상태 변경이 이 시간 안에 반영된다 */
export const SITEMAP_REVALIDATE = 300;

export const SITEMAP_KINDS = [
  "services",
  "collections",
  "teams",
  "users",
] as const;
export type SitemapKind = (typeof SITEMAP_KINDS)[number];

export interface SitemapCounts {
  services: number;
  collections: number;
  teams: number;
  users: number;
}

interface SitemapPage {
  items: { id: string; updatedAt: string }[];
  nextCursor: string | null;
}

/** 일시 장애는 예외로 올린다. 빈 사이트맵을 만들어 캐시하면 색인된 페이지가 내려갈 수 있으므로 5xx 로 응답해 재시도하게 한다 */
async function get<T>(path: string): Promise<T> {
  const res = await fetch(`${API_SERVER_BASE}${path}`, {
    next: { revalidate: SITEMAP_REVALIDATE },
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok)
    throw new Error(`사이트맵 목록을 읽지 못했어요 (${res.status}).`);
  const body = (await res.json()) as { success?: boolean; data?: T };
  if (!body.success || body.data == null)
    throw new Error("사이트맵 목록 응답이 올바르지 않아요.");
  return body.data;
}

export const fetchSitemapCounts = () =>
  get<SitemapCounts>("/api/seo/sitemap/counts");

/** `after` 커서 다음의 한 페이지(최대 SITEMAP_CHUNK 건, id 오름차순) */
export const fetchSitemapPage = (kind: SitemapKind, after?: string | null) =>
  get<SitemapPage>(
    `/api/seo/sitemap/${kind}?size=${SITEMAP_CHUNK}${after ? `&after=${encodeURIComponent(after)}` : ""}`,
  );

const chunkCount = (n: number) => Math.ceil(n / SITEMAP_CHUNK);

/** 사이트맵 파일 id 목록: 고정 페이지 `pages` + 종류별 `<종류>-<번호>` */
export function sitemapIds(counts: SitemapCounts): string[] {
  return [
    "pages",
    ...SITEMAP_KINDS.flatMap((kind) =>
      Array.from(
        { length: chunkCount(counts[kind]) },
        (_, i) => `${kind}-${i}`,
      ),
    ),
  ];
}

/** `services-3` 같은 id 를 종류와 번호로 푼다. 알 수 없으면 null */
export function parseSitemapId(
  id: string,
): { kind: SitemapKind; chunk: number } | null {
  const m = /^([a-z]+)-(\d{1,6})$/.exec(id);
  const kind = SITEMAP_KINDS.find((k) => k === m?.[1]);
  return m && kind ? { kind, chunk: Number(m[2]) } : null;
}

/** 대표 탐색 페이지: 홈·트렌딩·인기·최신과 카테고리별 대표(최신 기준). 임의 필터·검색·캠페인 주소는 넣지 않는다 */
export const STATIC_PATHS = [
  "/",
  "/trending",
  "/popular",
  "/latest",
  ...CATEGORIES.map((c) => `/latest?cat=${c.id}`),
];

const DETAIL_PATH: Record<SitemapKind, (id: string) => string> = {
  services: (id) => `/services/${id}`,
  collections: (id) => `/collections/${id}`,
  teams: (id) => `/teams/${id}`,
  users: (id) => `/users/${id}`,
};

export interface SitemapEntry {
  url: string;
  lastModified?: Date;
}

/**
 * 한 사이트맵 파일의 항목. `pages` 는 고정 대표 페이지(수정 시각을 알 수 없으므로 lastmod 를 넣지 않는다),
 * 그 밖에는 백엔드가 준 공개 대상과 실제 수정 시각이다. 앞 chunk 개 페이지는 커서로 건너뛴다.
 */
export async function sitemapEntries(id: string): Promise<SitemapEntry[]> {
  if (id === "pages")
    return STATIC_PATHS.flatMap((p) => {
      const url = siteHref(p);
      return url ? [{ url }] : [];
    });
  const parsed = parseSitemapId(id);
  if (!parsed) return [];
  let after: string | null = null;
  let page: SitemapPage = { items: [], nextCursor: null };
  for (let i = 0; i <= parsed.chunk; i++) {
    page = await fetchSitemapPage(parsed.kind, after);
    if (i < parsed.chunk) {
      if (!page.nextCursor) return [];
      after = page.nextCursor;
    }
  }
  return page.items.flatMap((item) => {
    const url = siteHref(DETAIL_PATH[parsed.kind](item.id));
    const modified = new Date(item.updatedAt);
    return url
      ? [
          {
            url,
            ...(Number.isNaN(modified.getTime())
              ? {}
              : { lastModified: modified }),
          },
        ]
      : [];
  });
}

/** `/sitemap.xml` 인덱스 본문 */
export function sitemapIndexXml(ids: string[]): string {
  const locs = ids
    .flatMap((id) => {
      const loc = siteHref(`/sitemaps/${id}.xml`);
      return loc ? [`  <sitemap><loc>${loc}</loc></sitemap>`] : [];
    })
    .join("\n");
  return `<?xml version="1.0" encoding="UTF-8"?>\n<sitemapindex xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${locs}\n</sitemapindex>\n`;
}

const xmlEscape = (v: string) =>
  v.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");

/** 개별 사이트맵 파일(urlset) 본문. lastmod 는 실제 수정 시각이 있을 때만 쓴다 */
export function sitemapXml(entries: SitemapEntry[]): string {
  const urls = entries
    .map(
      (e) =>
        `  <url><loc>${xmlEscape(e.url)}</loc>${e.lastModified ? `<lastmod>${e.lastModified.toISOString()}</lastmod>` : ""}</url>`,
    )
    .join("\n");
  return `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls}\n</urlset>\n`;
}
