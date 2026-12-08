import { realAuth } from "../auth/config";
import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import { ApiError } from "../errors";

/** 서비스 상세의 제작 일지 탭에 보일지. 작성 때마다 직접 고르며 기본값은 없다 */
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
/** 서비스 상세 제작 일지 탭의 목록 항목. 조회 수·반응 정보는 없다 */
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
  /** 이 서비스에 일지를 쓸 수 있는 제작자인지(개인 서비스 소유자, 팀 서비스의 팀 소유자·관리자) */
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
        "다른 화면에서 개발 일지가 변경됐어요. 다시 불러와 주세요.",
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

/** 목업에서 작성자 표시 정보를 알려 주는 방법. 모르는 회원은 이름 없는 작성자로 보인다 */
export type MockAuthors = (id: string) => ReflectionAuthor | null;
const unknownAuthor = (id: string): ReflectionAuthor => ({
  id,
  nickname: "작성자",
  username: "",
  avatarUrl: null,
});

/**
 * 서비스 상세의 제작 일지(공개 일지) 조회. 로그인 없이 읽을 수 있고 비공개 일지는 나오지 않는다.
 * 목업 모드에서는 이 브라우저에 저장된 모든 회원의 일지 중 공개로 표시한 것을 보여 준다(다른 브라우저·기기와는 공유되지 않는다).
 */
export const serviceReflectionApi = {
  list: async (
    serviceId: string,
    page: number,
    me?: { id: string; canWrite: boolean },
    authors?: MockAuthors,
  ): Promise<PublicReflectionPage> => {
    if (realAuth)
      return getJson<PublicReflectionPage>(
        `${publicPath(serviceId)}?page=${page}&size=20`,
      );
    const all = readAllMock()
      .filter(
        ({ note }) =>
          note.serviceId === serviceId && note.visibility === "PUBLIC",
      )
      .sort((a, b) => b.note.updatedAt.localeCompare(a.note.updatedAt));
    return {
      page,
      size: 20,
      total: all.length,
      canWrite: !!me?.canWrite,
      items: all.slice(page * 20, (page + 1) * 20).map(({ userId, note }) => ({
        id: note.id,
        title: note.title,
        excerpt: note.body.slice(0, 160),
        author: authors?.(userId) ?? unknownAuthor(userId),
        createdAt: note.createdAt,
        updatedAt: note.updatedAt,
      })),
    };
  },
  get: async (
    serviceId: string,
    id: string,
    me?: { id: string },
    authors?: MockAuthors,
  ): Promise<PublicReflectionEntry> => {
    if (realAuth)
      return getJson<PublicReflectionEntry>(
        `${publicPath(serviceId)}/${encodeURIComponent(id)}`,
      );
    const found = readAllMock().find(
      ({ note }) => note.id === id && note.serviceId === serviceId,
    );
    if (!found || found.note.visibility !== "PUBLIC")
      throw new ApiError("notFound");
    const { userId, note } = found;
    return {
      id: note.id,
      serviceId: note.serviceId,
      serviceName: note.serviceName,
      title: note.title,
      body: note.body,
      author: authors?.(userId) ?? unknownAuthor(userId),
      createdAt: note.createdAt,
      updatedAt: note.updatedAt,
      // 목업에서 수정·삭제는 일지를 쓴 회원 본인만 할 수 있다(저장소가 회원별이다)
      canManage: me?.id === userId,
    };
  },
};

const MOCK_KEY = "webter:reflections:";

function readAllMock(): { userId: string; note: ReflectionEntry }[] {
  const found: { userId: string; note: ReflectionEntry }[] = [];
  try {
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (!key?.startsWith(MOCK_KEY)) continue;
      const notes = JSON.parse(localStorage.getItem(key) ?? "[]");
      if (!Array.isArray(notes)) continue;
      for (const note of notes as ReflectionEntry[])
        found.push({ userId: key.slice(MOCK_KEY.length), note });
    }
  } catch {
    // 저장소를 읽지 못하면 공개 일지가 없는 것으로 본다
  }
  return found;
}
