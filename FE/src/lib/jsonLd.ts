import { SITE_NAME } from "@/lib/shareMetadata";
import { siteHref } from "@/lib/site";

/**
 * 구조화 데이터(JSON-LD) 생성기. 입력은 화면에 이미 표시되는 공개 정보뿐이다.
 * - 실제 금액을 알 수 없으므로 offers·price 를 만들지 않는다. 가격 유형이 '무료'일 때만 isAccessibleForFree 를 쓴다.
 * - 추천·비추천은 별점(aggregateRating)으로 바꾸지 않는다.
 * - 로그인 이메일·연락 이메일·비공개 정보·분석 수치는 받지도 담지도 않는다.
 * 출력은 serializeJsonLd 로 직렬화해 `<script>` 에 넣는다.
 */
export type JsonLd = Record<string, unknown>;

const CONTEXT = "https://schema.org";

/** 값이 없는 항목은 뺀다 */
function compact<T extends JsonLd>(obj: T): JsonLd {
  return Object.fromEntries(
    Object.entries(obj).filter(
      ([, v]) =>
        v !== undefined &&
        v !== null &&
        v !== "" &&
        !(Array.isArray(v) && v.length === 0),
    ),
  );
}

const withUrl = (path: string) => siteHref(path) ?? undefined;

/** 홈: WebSite + Organization */
export function homeLd(description: string): JsonLd[] {
  const url = withUrl("/");
  return [
    compact({
      "@context": CONTEXT,
      "@type": "WebSite",
      name: SITE_NAME,
      url,
      description,
      inLanguage: "ko",
    }),
    compact({
      "@context": CONTEXT,
      "@type": "Organization",
      name: SITE_NAME,
      url,
      logo: withUrl("/brand/webter-mini-background.png"),
    }),
  ];
}

export interface Crumb {
  name: string;
  path: string;
}

/** 탐색 경로(홈 → … → 현재). 주소를 만들 수 없으면(SITE_URL 없음) 만들지 않는다 */
export function breadcrumbLd(crumbs: Crumb[]): JsonLd | null {
  if (!siteHref("/") || crumbs.length === 0) return null;
  return {
    "@context": CONTEXT,
    "@type": "BreadcrumbList",
    itemListElement: crumbs.map((c, i) => ({
      "@type": "ListItem",
      position: i + 1,
      name: c.name,
      item: siteHref(c.path),
    })),
  };
}

/** 카테고리·트렌딩·인기·최신 같은 대표 탐색 페이지 */
export function listPageLd(input: {
  name: string;
  description: string;
  path: string;
}): JsonLd {
  return compact({
    "@context": CONTEXT,
    "@type": "CollectionPage",
    name: input.name,
    description: input.description,
    url: withUrl(input.path),
    isPartOf: { "@type": "WebSite", name: SITE_NAME },
    inLanguage: "ko",
  });
}

export interface ServiceLdInput {
  id: string;
  name: string;
  tagline: string;
  /** 절대 주소만 */
  image: string | null;
  categoryLabel: string | null;
  free: boolean;
  /** 제재되지 않은 제작자만. 이름은 화면에 보이는 값 */
  creator: { kind: "person" | "team"; name: string; path: string } | null;
}

/** 서비스 상세: WebApplication. 가격(offers)·별점은 만들지 않는다 */
export function serviceLd(s: ServiceLdInput): JsonLd {
  return compact({
    "@context": CONTEXT,
    "@type": "WebApplication",
    name: s.name,
    description: s.tagline,
    url: withUrl(`/services/${s.id}`),
    image: s.image ?? undefined,
    applicationCategory: s.categoryLabel ?? undefined,
    operatingSystem: "Web",
    isAccessibleForFree: s.free ? true : undefined,
    inLanguage: "ko",
    creator: s.creator
      ? compact({
          "@type": s.creator.kind === "team" ? "Organization" : "Person",
          name: s.creator.name,
          url: withUrl(s.creator.path),
        })
      : undefined,
  });
}

/** 컬렉션: CollectionPage + ItemList(화면에 보이는 서비스) */
export function collectionLd(input: {
  id: string;
  name: string;
  description: string;
  image: string | null;
  services: { id: string; name: string }[];
}): JsonLd {
  return compact({
    "@context": CONTEXT,
    "@type": "CollectionPage",
    name: input.name,
    description: input.description,
    url: withUrl(`/collections/${input.id}`),
    image: input.image ?? undefined,
    inLanguage: "ko",
    mainEntity: {
      "@type": "ItemList",
      numberOfItems: input.services.length,
      itemListElement: input.services.map((s, i) => ({
        "@type": "ListItem",
        position: i + 1,
        name: s.name,
        url: withUrl(`/services/${s.id}`),
      })),
    },
  });
}

/** 개인 프로필: ProfilePage + Person. 연락 이메일·외부 링크는 담지 않는다 */
export function personProfileLd(input: {
  id: string;
  nickname: string;
  username: string;
  bio: string;
  image: string | null;
}): JsonLd {
  const url = withUrl(`/users/${input.id}`);
  return compact({
    "@context": CONTEXT,
    "@type": "ProfilePage",
    url,
    mainEntity: compact({
      "@type": "Person",
      name: input.nickname,
      alternateName: `@${input.username}`,
      description: input.bio,
      image: input.image ?? undefined,
      url,
    }),
  });
}

/** 팀 프로필: ProfilePage + Organization(팀) */
export function teamProfileLd(input: {
  id: string;
  name: string;
  publicId: string | null;
  bio: string;
  image: string | null;
}): JsonLd {
  const url = withUrl(`/teams/${encodeURIComponent(input.id)}`);
  return compact({
    "@context": CONTEXT,
    "@type": "ProfilePage",
    url,
    mainEntity: compact({
      "@type": "Organization",
      name: input.name,
      alternateName: input.publicId ? `@${input.publicId}` : undefined,
      description: input.bio,
      logo: input.image ?? undefined,
      url,
    }),
  });
}
