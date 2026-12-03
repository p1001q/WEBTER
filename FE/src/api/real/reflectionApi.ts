import { realAuth } from "../auth/config";
import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import { ApiError } from "../errors";

/** 서비스 상세의 제작 회고 탭에 보일지. 작성 때마다 직접 고르며 기본값은 없다 */
export type ReflectionVisibility = "PUBLIC" | "PRIVATE";

export interface ReflectionEntry {
  id: string;
  serviceId: string | null;
  serviceName: string;
  title: string;
  body: string;
  visibility: ReflectionVisibility;
  revision: string;
  createdAt: string;
  updatedAt: string;
}
export interface ReflectionSummary {
  id: string;
  serviceId: string | null;
  serviceName: string;
  title: string;
  excerpt: string;
  visibility: ReflectionVisibility;
  updatedAt: string;
}
export interface ReflectionPage {
  items: ReflectionSummary[];
  total: number;
  page: number;
  size: number;
}
export interface ReflectionInput {
  serviceId: string | null;
  title: string;
  body: string;
  visibility: ReflectionVisibility;
}

export interface ReflectionAuthor {
  id: string;
  nickname: string;
  username: string;
  avatarUrl: string | null;
}
/** 서비스 상세 제작 회고 탭의 목록 항목. 조회 수·반응 정보는 없다 */
export interface PublicReflectionSummary {
  id: string;
  title: string;
  excerpt: string;
  author: ReflectionAuthor;
  createdAt: string;
  updatedAt: string;
}
export interface PublicReflectionPage {
  items: PublicReflectionSummary[];
  total: number;
  page: number;
  size: number;
  /** 이 서비스에 회고를 쓸 수 있는 제작자인지(개인 서비스 소유자, 팀 서비스의 팀 소유자·관리자) */
  canWrite: boolean;
}
export interface PublicReflectionEntry {
  id: string;
  serviceId: string | null;
  serviceName: string;
  title: string;
  body: string;
  author: ReflectionAuthor;
  createdAt: string;
  updatedAt: string;
  canManage: boolean;
}
type BackendEntry = Omit<ReflectionEntry, "serviceId"> & {
  serviceId: number | null;
};
const path = "/api/users/me/reflections";
const entry = (value: BackendEntry): ReflectionEntry => ({
  ...value,
  serviceId: value.serviceId == null ? null : String(value.serviceId),
});

export function reflectionApi(userId: string) {
  const key = `webter:reflections:${userId}`;
  const read = (): ReflectionEntry[] =>
    JSON.parse(localStorage.getItem(key) ?? "[]");
  const write = (items: ReflectionEntry[]) =>
    localStorage.setItem(key, JSON.stringify(items));
  const check = (items: ReflectionEntry[], id: string, revision?: string) => {
    const note = items.find((item) => item.id === id);
    if (!note) throw new ApiError("notFound");
    if (revision && note.revision !== revision)
      throw new ApiError(
        "rule",
        "다른 화면에서 개발 회고가 변경됐어요. 다시 불러와 주세요.",
        "REFLECTION_409_01",
      );
    return note;
  };
  return {
    list: async (page: number, serviceId = ""): Promise<ReflectionPage> => {
      if (realAuth) {
        const params = new URLSearchParams({
          page: String(page),
          size: "20",
          ...(serviceId ? { serviceId } : {}),
        });
        const result = await getJson<
          Omit<ReflectionPage, "items"> & {
            items: (Omit<ReflectionSummary, "serviceId"> & {
              serviceId: number | null;
            })[];
          }
        >(`${path}?${params}`);
        return {
          ...result,
          items: result.items.map((item) => ({
            ...item,
            serviceId: item.serviceId == null ? null : String(item.serviceId),
          })),
        };
      }
      const all = read()
        .filter((note) => !serviceId || note.serviceId === serviceId)
        .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt));
      return {
        page,
        size: 20,
        total: all.length,
        items: all.slice(page * 20, (page + 1) * 20).map((note) => ({
          ...note,
          visibility: note.visibility ?? "PRIVATE",
          excerpt: note.body.slice(0, 160),
        })),
      };
    },
    get: async (id: string) =>
      realAuth
        ? entry(
            await getJson<BackendEntry>(`${path}/${encodeURIComponent(id)}`),
          )
        : (() => {
            const note = check(read(), id);
            return { ...note, visibility: note.visibility ?? "PRIVATE" };
          })(),
    save: async (
      note: ReflectionEntry | null,
      input: ReflectionInput,
      serviceName: string,
    ) => {
      if (realAuth) {
        const body = {
          ...input,
          serviceId: input.serviceId == null ? null : Number(input.serviceId),
        };
        return entry(
          note
            ? await putJson<BackendEntry>(
                `${path}/${encodeURIComponent(note.id)}`,
                { ...body, revision: note.revision },
              )
            : await postJson<BackendEntry>(path, body),
        );
      }
      const all = read();
      if (note) check(all, note.id, note.revision);
      const now = new Date().toISOString();
      const result: ReflectionEntry = {
        ...input,
        title: input.title.trim(),
        body: input.body,
        visibility: input.visibility,
        serviceName,
        id: note?.id ?? crypto.randomUUID(),
        revision: crypto.randomUUID(),
        createdAt: note?.createdAt ?? now,
        updatedAt: now,
      };
      write([result, ...all.filter((item) => item.id !== result.id)]);
      return result;
    },
    remove: async (note: ReflectionEntry) => {
      if (realAuth)
        return deleteJson<null>(
          `${path}/${encodeURIComponent(note.id)}?revision=${encodeURIComponent(note.revision)}`,
        ).then(() => {});
      const all = read();
      check(all, note.id, note.revision);
      write(all.filter((item) => item.id !== note.id));
    },
  };
}
export type ReflectionApi = ReturnType<typeof reflectionApi>;

const publicPath = (serviceId: string) =>
  `/api/services/${encodeURIComponent(serviceId)}/reflections`;

/**
 * 서비스 상세의 제작 회고(공개 회고) 조회. 로그인 없이 읽을 수 있고 비공개 회고는 나오지 않는다.
 * 목업 모드에서는 이 브라우저에 저장된 회고 중 공개로 표시한 것만 보여 준다.
 */
export const serviceReflectionApi = {
  list: async (
    serviceId: string,
    page: number,
    me?: { id: string; canWrite: boolean },
  ): Promise<PublicReflectionPage> => {
    if (realAuth)
      return getJson<PublicReflectionPage>(
        `${publicPath(serviceId)}?page=${page}&size=20`,
      );
    const mine = me ? readMock(me.id) : [];
    const all = mine
      .filter((n) => n.serviceId === serviceId && n.visibility === "PUBLIC")
      .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt));
    return {
      page,
      size: 20,
      total: all.length,
      canWrite: !!me?.canWrite,
      items: all.slice(page * 20, (page + 1) * 20).map((n) => ({
        id: n.id,
        title: n.title,
        excerpt: n.body.slice(0, 160),
        author: { id: me!.id, nickname: "나", username: "me", avatarUrl: null },
        createdAt: n.createdAt,
        updatedAt: n.updatedAt,
      })),
    };
  },
  get: async (
    serviceId: string,
    id: string,
    me?: { id: string },
  ): Promise<PublicReflectionEntry> => {
    if (realAuth)
      return getJson<PublicReflectionEntry>(
        `${publicPath(serviceId)}/${encodeURIComponent(id)}`,
      );
    const note = (me ? readMock(me.id) : []).find(
      (n) => n.id === id && n.serviceId === serviceId,
    );
    if (!note || note.visibility !== "PUBLIC") throw new ApiError("notFound");
    return {
      id: note.id,
      serviceId: note.serviceId,
      serviceName: note.serviceName,
      title: note.title,
      body: note.body,
      author: { id: me!.id, nickname: "나", username: "me", avatarUrl: null },
      createdAt: note.createdAt,
      updatedAt: note.updatedAt,
      canManage: true,
    };
  },
};

function readMock(userId: string): ReflectionEntry[] {
  try {
    return JSON.parse(
      localStorage.getItem(`webter:reflections:${userId}`) ?? "[]",
    );
  } catch {
    return [];
  }
}
