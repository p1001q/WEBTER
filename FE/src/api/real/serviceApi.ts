import type {
  CategoryId,
  Device,
  Lang,
  Price,
  ProjectType,
  PubState,
  Service,
  ThumbSpec,
  User,
} from "../types";
import type { TeamRef } from "../teamTypes";
import { ID_BY_CODE } from "./codes";

/** 백엔드 서비스 응답(GET /api/services). 열거형은 DB 코드값이다 */
export interface BackendService {
  id: string;
  name: string;
  tagline: string;
  description: string | null;
  url: string;
  githubUrl: string | null;
  /** 개인 소유 서비스의 소유자. 팀 소유 서비스는 null */
  owner: { id: string; username: string; nickname: string } | null;
  /** 팀 소유 서비스의 팀(제재된 팀은 이름 "비공개된 팀", 아이디·이미지 null). 개인 소유는 null */
  team: TeamRef | null;
  /** 상세와 내 서비스 응답에만 있다 */
  viewer?: { canManage: boolean; canDelete: boolean } | null;
  createdAt: string;
  categories: string[];
  tags: string[];
  projectType: "TOY" | "SIDE" | "COMMERCIAL";
  devices: ("PC" | "MOBILE")[];
  priceType: "FREE" | "PAID" | "FREEMIUM";
  languages: ("KO" | "EN")[];
  availability: "AVAILABLE" | "UNAVAILABLE";
  unavailableReason: string | null;
  visibility: "PUBLIC" | "TEMP_HIDDEN" | "HIDDEN";
  hiddenReason: string | null;
  iconUrl: string | null;
  thumbnailUrl: string | null;
  previewRatio: "LANDSCAPE" | "PORTRAIT";
  previewFit: "COVER" | "CONTAIN";
  previewImages: string[];
  allowGuestReviews: boolean;
  allowAnonymousReviews: boolean;
  allowAnonymousComments: boolean;
  views: number;
  clicks: number;
  likes: number;
  saves: number;
  reviews: { up: number; down: number; none: number };
  scores: { threeDays: number; week: number; month: number; day?: number };
  versions: {
    id: string;
    version: string;
    title: string;
    content: string;
    createdAt: string;
  }[];
}

export interface BackendServicePage {
  items: BackendService[];
  page: number;
  size: number;
  total: number;
  /** 검색어가 있을 때만 온다. 앞의 directTotal개가 직접 일치, 나머지는 표현으로 연결한 카테고리의 서비스 */
  search?: { directTotal: number; mappedCategories: string[] } | null;
}

const TYPE: Record<BackendService["projectType"], ProjectType> = {
  TOY: "toy",
  SIDE: "side",
  COMMERCIAL: "pro",
};
const DEVICE: Record<BackendService["devices"][number], Device> = {
  PC: "pc",
  MOBILE: "mobile",
};
const PRICE: Record<BackendService["priceType"], Price> = {
  FREE: "free",
  PAID: "paid",
  FREEMIUM: "partial",
};
const LANG: Record<BackendService["languages"][number], Lang> = {
  KO: "ko",
  EN: "en",
};
const PUB: Record<BackendService["visibility"], PubState> = {
  PUBLIC: "public",
  TEMP_HIDDEN: "temp",
  HIDDEN: "private",
};

/** 이미지가 없는 서비스의 대표 그림(용도별 색). 실제 썸네일을 올리면 쓰이지 않는다 */
const THUMB_BY_CAT: Record<CategoryId, ThumbSpec> = {
  play: { kind: "default", bg: "#E6EFE0", a: "#3E6B4F", b: "#F2DB94" },
  creative: { kind: "default", bg: "#F1E0E3", a: "#7A3B4A", b: "#F7F5EF" },
  life: { kind: "default", bg: "#F1E7DC", a: "#8A5A36", b: "#F7F5EF" },
  learn: { kind: "default", bg: "#E2ECEB", a: "#2F5D62", b: "#F7F5EF" },
  tools: { kind: "default", bg: "#E4E8F0", a: "#35445C", b: "#F2DB94" },
  etc: { kind: "default", bg: "#EBEAE4", a: "#55524A", b: "#F7F5EF" },
};

/** 서버가 준 시각을 한국 시간 기준 YYYY-MM-DD로 바꾼다 */
export const ymd = (iso: string) =>
  new Date(iso).toLocaleDateString("sv-SE", { timeZone: "Asia/Seoul" });

export function mapService(b: BackendService): Service {
  const cats = b.categories.flatMap((c) =>
    ID_BY_CODE[c] ? [ID_BY_CODE[c]] : [],
  );
  const hasIcon = b.iconUrl !== null;
  const hasThumb = b.thumbnailUrl !== null;
  return {
    id: b.id,
    name: b.name,
    tagline: b.tagline,
    desc: b.description ?? "",
    url: b.url,
    owner: b.owner?.id ?? "",
    created: ymd(b.createdAt),
    cats,
    type: TYPE[b.projectType],
    devices: b.devices.map((d) => DEVICE[d]),
    price: PRICE[b.priceType],
    team: b.team,
    langs: b.languages.map((l) => LANG[l]),
    tags: b.tags,
    github: b.githubUrl,
    use: b.availability === "AVAILABLE" ? "live" : "stop",
    stopReason: b.unavailableReason ?? "",
    pub: PUB[b.visibility],
    pubReason: b.hiddenReason ?? "",
    hasIcon,
    hasThumb,
    iconImg: b.iconUrl,
    thumbImg: b.thumbnailUrl,
    previews:
      b.previewImages.length > 0
        ? {
            ratio: b.previewRatio === "PORTRAIT" ? "port" : "land",
            fit: b.previewFit === "CONTAIN" ? "contain" : "cover",
            count: b.previewImages.length,
            imgs: b.previewImages,
          }
        : null,
    allowGuest: b.allowGuestReviews,
    allowAnon: b.allowAnonymousReviews,
    allowAnonComment: b.allowAnonymousComments,
    views: b.views,
    clicks: b.clicks,
    likes: b.likes,
    saves: b.saves,
    rv: { up: b.reviews.up, down: b.reviews.down, none: b.reviews.none },
    sc: [b.scores.threeDays, b.scores.week, b.scores.month, b.scores.day ?? 0],
    versions: b.versions.map((v) => ({
      id: v.id,
      ver: v.version,
      title: v.title,
      body: v.content,
      date: ymd(v.createdAt),
    })),
    thumb: THUMB_BY_CAT[cats[0] ?? "etc"],
    viewer: b.viewer ?? null,
  };
}

/**
 * 저장했지만 비공개된 다른 회원의 서비스. 공개 목록에 없어 이름과 공개 상태만 알고, 마이페이지 저장 탭에서
 * 이름과 저장 해제만 보여 준다(이미지·사유·집계는 비워 둔다).
 */
export function savedHiddenService(
  id: string,
  name: string,
  visibility: "TEMP_HIDDEN" | "HIDDEN",
): Service {
  return {
    id,
    name,
    tagline: "",
    desc: "",
    url: "",
    owner: "",
    created: "",
    cats: [],
    type: "side",
    devices: [],
    price: "free",
    team: null,
    langs: [],
    tags: [],
    github: null,
    use: "live",
    stopReason: "",
    pub: PUB[visibility],
    pubReason: "",
    hasIcon: false,
    hasThumb: false,
    iconImg: null,
    thumbImg: null,
    previews: null,
    allowGuest: false,
    allowAnon: false,
    allowAnonComment: false,
    views: 0,
    clicks: 0,
    likes: 0,
    saves: 0,
    rv: { up: 0, down: 0, none: 0 },
    sc: [0, 0, 0, 0],
    versions: [],
    thumb: THUMB_BY_CAT.etc,
  };
}

/** 제작자 정보(공개 항목만). 소개·링크는 프로필 API를 붙일 때 채운다 */
export const makerToUser = (m: {
  id: string;
  username: string;
  nickname: string;
}): User => ({
  id: m.id,
  nick: m.nickname,
  handle: m.username,
  color: "#E3E8F0",
  bio: "",
  links: [],
});

/** 서비스의 개인 소유자 회원 정보. 팀 소유 서비스는 없다 */
export const makersOf = (b: BackendService): User[] =>
  b.owner ? [makerToUser(b.owner)] : [];

const PAGE_SIZE = 100;
/**
 * 한 번에 모으는 서비스의 상한. 이 목록은 상세·카드가 서비스 정보를 바로 찾는 캐시일 뿐이고
 * 순위·필터·집계·개수는 서버가 전체 공개 서비스로 계산한다(화면이 이 목록으로 전체를 계산하지 않는다).
 */
const MAX_SERVICES = 1000;

/**
 * 공개 서비스를 최신순으로 상한(MAX_SERVICES)까지 받아 앱 상태의 초기 서비스 캐시로 쓴다.
 * 목록·검색·순위·사이드바 개수는 이 목록이 아니라 서버 조회로 처리한다.
 */
export async function fetchPublicServices(
  base: string,
): Promise<BackendService[]> {
  const out: BackendService[] = [];
  for (let page = 0; out.length < MAX_SERVICES; page++) {
    const res = await fetch(
      `${base}/api/services?size=${PAGE_SIZE}&page=${page}`,
      { cache: "no-store", signal: AbortSignal.timeout(10_000) },
    );
    const body = (await res.json()) as {
      success: boolean;
      data: BackendServicePage;
    };
    if (!res.ok || !body.success)
      throw new Error("서비스 목록을 불러오지 못했어요.");
    out.push(...body.data.items);
    if ((page + 1) * PAGE_SIZE >= body.data.total) break;
  }
  return out;
}
