import { ApiError } from "../errors";
import type {
  CollectionApi,
  CollectionDetail,
  CollectionItem,
  CollectionNode,
  CollectionSummary,
  CollectionVisibility,
  ServiceBrief,
} from "../collectionTypes";
import type { Page } from "../teamTypes";
import { teamApi } from "../teams";
import { ME_ID, SEED_SERVICES, SEED_USERS } from "./seed";
import {
  addNodeBlock,
  COLLECTION_LIMITS,
  countItems,
  countNodes,
  findNode,
  flattenItems,
  moveItem,
  moveNode,
  moveNodeBlock,
  nodeImpact,
  visibleItemCount,
} from "@/domain/collectionTree";
import { canManageTeam } from "@/domain/team";

interface Stored {
  id: string;
  title: string;
  summary: string;
  description: string;
  coverImageUrl: string | null;
  visibility: CollectionVisibility;
  moderation: CollectionSummary["moderation"];
  ownerUserId: string | null;
  ownerTeamId: string | null;
  createdAt: string;
  updatedAt: string;
  firstPublishedAt: string | null;
  tree: CollectionNode;
  likes: Set<string>;
  saves: Set<string>;
  seq: number;
}

const rule = (msg: string) => new ApiError("rule", msg);
const root = (
  items: CollectionItem[] = [],
  children: CollectionNode[] = [],
): CollectionNode => ({
  id: null,
  name: null,
  depth: 1,
  position: 0,
  items,
  children,
});
const item = (n: number, serviceId: string): CollectionItem => ({
  itemId: `i${n}`,
  position: 0,
  hidden: false,
  service: brief(serviceId),
});
function brief(id: string): ServiceBrief | null {
  const s = SEED_SERVICES.find((x) => x.id === id);
  if (!s) return null;
  const owner = SEED_USERS[s.owner];
  return {
    id: s.id,
    name: s.name,
    tagline: s.tagline,
    createdAt: s.created,
    likes: s.likes,
    categories: s.cats,
    iconUrl: s.iconImg ?? null,
    thumbnailUrl: s.thumbImg ?? null,
    availability: s.use === "live" ? "AVAILABLE" : "UNAVAILABLE",
    owner: owner
      ? { id: owner.id, username: owner.handle, nickname: owner.nick }
      : null,
    team: s.team,
  };
}

/** 목업 컬렉션 저장소. 새로 고치면 처음 상태로 돌아간다 */
export function createCollectionMock(
  meId: () => string = () => ME_ID,
): CollectionApi {
  const iso = () => new Date().toISOString();
  let next = 3;
  const live = SEED_SERVICES.filter((s) => s.pub === "public");
  const ids = live.map((s) => s.id);
  const tree1 = root(
    [item(1, ids[0]), item(2, ids[1])],
    [
      {
        id: "n1",
        name: "도구",
        depth: 2,
        position: 0,
        items: [item(3, ids[2]), item(4, ids[3])],
        children: [
          {
            id: "n2",
            name: "생산성",
            depth: 3,
            position: 0,
            items: [item(5, ids[4])],
            children: [],
          },
        ],
      },
    ],
  );
  const all: Stored[] = [
    {
      id: "1",
      title: "작은 도구 모음",
      summary: "퇴근 후 만든 작고 쓸모 있는 서비스들",
      description: "## 소개\n한 줄로 설명되는 도구를 모았어요.",
      coverImageUrl: null,
      visibility: "PUBLIC",
      moderation: "NORMAL",
      ownerUserId: ME_ID,
      ownerTeamId: null,
      createdAt: iso(),
      updatedAt: iso(),
      firstPublishedAt: iso(),
      tree: tree1,
      likes: new Set(["u_bori"]),
      saves: new Set(),
      seq: 6,
    },
    {
      id: "2",
      title: "제작단 추천 놀이",
      summary: "웹터 제작단이 고른 짧은 게임",
      description: "",
      coverImageUrl: null,
      visibility: "PUBLIC",
      moderation: "NORMAL",
      ownerUserId: null,
      ownerTeamId: "1",
      createdAt: iso(),
      updatedAt: iso(),
      firstPublishedAt: iso(),
      tree: root([item(7, ids[5] ?? ids[0])]),
      likes: new Set(),
      saves: new Set(),
      seq: 8,
    },
  ];
  const find = (id: string) => {
    const c = all.find((x) => x.id === id);
    if (!c) throw new ApiError("notFound", "컬렉션을 찾을 수 없어요.");
    return c;
  };
  const myTeamRoles = async () =>
    new Map((await teamApi.myTeams()).items.map((t) => [t.id, t.role]));
  const canManage = async (c: Stored) =>
    c.ownerUserId
      ? c.ownerUserId === meId()
      : canManageTeam((await myTeamRoles()).get(c.ownerTeamId!) ?? null);
  const need = async (c: Stored) => {
    if (!(await canManage(c)))
      throw new ApiError("forbidden", "이 컬렉션을 관리할 권한이 없어요.");
  };
  /** 비관리자에게는 숨김 서비스가 아예 없다 */
  const visibleTree = (n: CollectionNode): CollectionNode => ({
    ...n,
    items: n.items.filter((i) => i.service),
    children: n.children.map(visibleTree),
  });
  const maker = async (c: Stored) => {
    if (c.ownerUserId) {
      const u = SEED_USERS[c.ownerUserId];
      return {
        owner: {
          id: c.ownerUserId,
          username: u?.handle ?? "",
          nickname: u?.nick ?? "",
        },
        team: null,
      };
    }
    const t = await teamApi.get(c.ownerTeamId!).catch(() => null);
    return {
      owner: null,
      team: t && {
        id: t.id,
        publicId: t.publicId,
        name: t.name,
        avatarUrl: t.avatarUrl,
        moderated: t.moderated,
      },
    };
  };
  const summary = async (c: Stored): Promise<CollectionSummary> => {
    const manage = await canManage(c);
    const mine = meId();
    const own =
      c.ownerUserId === mine ||
      (!!c.ownerTeamId && (await myTeamRoles()).has(c.ownerTeamId));
    const open = c.visibility === "PUBLIC" && c.moderation === "NORMAL";
    return {
      ownerAvatarUrl: null,
      liked: !!mine && c.likes.has(mine),
      saved: !!mine && c.saves.has(mine),
      canLike: !!mine && open && !own,
      canSave: !!mine && open && !manage,
      id: c.id,
      title: c.title,
      summary: c.summary,
      coverImageUrl: c.coverImageUrl,
      visibility: c.visibility,
      moderation: c.moderation,
      ...(await maker(c)),
      serviceCount: visibleItemCount(visibleTree(c.tree)),
      ...(manage ? { totalItemCount: countItems(c.tree) } : {}),
      likeCount: c.likes.size,
      saveCount: [...c.saves].filter((u) => u !== c.ownerUserId).length,
      createdAt: c.createdAt,
      updatedAt: c.updatedAt,
    };
  };
  const detail = async (c: Stored): Promise<CollectionDetail> => {
    const manage = await canManage(c);
    const mine = meId();
    const roles = await myTeamRoles();
    const own =
      c.ownerUserId === mine || (!!c.ownerTeamId && roles.has(c.ownerTeamId));
    return {
      ...(await summary(c)),
      description: c.description,
      firstPublishedAt: c.firstPublishedAt,
      liked: c.likes.has(mine),
      canLike: !own,
      saved: c.saves.has(mine),
      canSave: !own && c.visibility === "PUBLIC",
      manage: manage
        ? {
            totalItemCount: countItems(c.tree),
            itemLimit: COLLECTION_LIMITS.items,
            nodeCount: countNodes(c.tree),
            nodeLimit: COLLECTION_LIMITS.nodes,
            maxDepth: COLLECTION_LIMITS.maxDepth,
            canEditVisibility: c.moderation === "NORMAL",
          }
        : null,
      tree: manage ? c.tree : visibleTree(c.tree),
    };
  };
  const readable = async (c: Stored) =>
    (await canManage(c)) ||
    (c.visibility === "PUBLIC" && c.moderation === "NORMAL");
  const page = <T>(items: T[], p: number, size = 20): Page<T> => ({
    items: items.slice(p * size, (p + 1) * size),
    page: p,
    size,
    total: items.length,
  });
  const publicOnes = () =>
    all.filter((c) => c.visibility === "PUBLIC" && c.moderation === "NORMAL");
  const touch = (c: Stored) => {
    c.updatedAt = iso();
  };
  const checkText = (i: {
    title: string;
    summary: string;
    description: string;
  }) => {
    if (!i.title.trim() || i.title.length > COLLECTION_LIMITS.title)
      throw rule(`제목은 1~${COLLECTION_LIMITS.title}자로 입력해 주세요.`);
    if (!i.summary.trim() || i.summary.length > COLLECTION_LIMITS.summary)
      throw rule(
        `한 줄 소개는 1~${COLLECTION_LIMITS.summary}자로 입력해 주세요.`,
      );
    if (i.description.length > COLLECTION_LIMITS.description)
      throw rule(
        `상세 설명은 ${COLLECTION_LIMITS.description}자까지 입력할 수 있어요.`,
      );
  };

  return {
    list: async (sort, q, p = 0, owner) => {
      const key = q.trim().toLowerCase();
      const rows = await Promise.all(
        publicOnes()
          .filter(
            (c) => !key || (c.title + c.summary).toLowerCase().includes(key),
          )
          .map(async (c) => ({ c, s: await summary(c) })),
      );
      const kept = owner
        ? rows.filter((r) => (owner === "TEAM") === !!r.s.team)
        : rows;
      kept.sort((a, b) =>
        sort === "POPULAR"
          ? b.s.likeCount - a.s.likeCount ||
            b.s.createdAt.localeCompare(a.s.createdAt)
          : sort === "OLDEST"
            ? a.s.createdAt.localeCompare(b.s.createdAt)
            : b.s.createdAt.localeCompare(a.s.createdAt),
      );
      return page(
        kept.map((r) => r.s),
        p,
      );
    },
    get: async (id) => {
      const c = find(id);
      if (!(await readable(c)))
        throw new ApiError("notFound", "컬렉션을 찾을 수 없어요.");
      return detail(c);
    },
    create: async (input) => {
      checkText(input);
      const owner =
        input.ownership.type === "TEAM"
          ? { ownerUserId: null, ownerTeamId: input.ownership.teamId }
          : { ownerUserId: meId(), ownerTeamId: null };
      if (owner.ownerTeamId) {
        const role = (await myTeamRoles()).get(owner.ownerTeamId);
        if (!canManageTeam(role ?? null))
          throw new ApiError(
            "forbidden",
            "팀 컬렉션은 소유자와 관리자만 만들 수 있어요.",
          );
      }
      const same = all.filter((c) =>
        owner.ownerTeamId
          ? c.ownerTeamId === owner.ownerTeamId
          : c.ownerUserId === owner.ownerUserId,
      ).length;
      const limit = owner.ownerTeamId
        ? COLLECTION_LIMITS.team
        : COLLECTION_LIMITS.personal;
      if (same >= limit)
        throw rule(
          `컬렉션은 ${owner.ownerTeamId ? "팀" : "개인"}당 ${limit}개까지 만들 수 있어요.`,
        );
      if (input.visibility === "PUBLIC")
        throw rule(
          "서비스를 1개 이상 담은 뒤에 공개할 수 있어요. 비공개로 만든 뒤 서비스를 담아 주세요.",
        );
      const c: Stored = {
        id: String(next++),
        title: input.title.trim(),
        summary: input.summary.trim(),
        description: input.description,
        coverImageUrl: input.coverImageUrl,
        visibility: "PRIVATE",
        moderation: "NORMAL",
        ...owner,
        createdAt: iso(),
        updatedAt: iso(),
        firstPublishedAt: null,
        tree: root(),
        likes: new Set(),
        saves: new Set(),
        seq: 1,
      };
      all.push(c);
      return detail(c);
    },
    update: async (id, input) => {
      const c = find(id);
      await need(c);
      checkText(input);
      Object.assign(c, {
        title: input.title.trim(),
        summary: input.summary.trim(),
        description: input.description,
        coverImageUrl: input.coverImageUrl,
      });
      touch(c);
      return detail(c);
    },
    setVisibility: async (id, visibility) => {
      const c = find(id);
      await need(c);
      if (c.moderation !== "NORMAL")
        throw new ApiError(
          "forbidden",
          "운영진이 숨긴 컬렉션은 공개로 바꿀 수 없어요.",
        );
      if (visibility === "PUBLIC" && !c.firstPublishedAt) {
        if (flattenItems(c.tree).length < 1)
          throw rule("최초 공개는 서비스를 1개 이상 담은 뒤에 할 수 있어요.");
        c.firstPublishedAt = iso();
      }
      c.visibility = visibility;
      touch(c);
      return detail(c);
    },
    remove: async (id) => {
      const c = find(id);
      await need(c);
      all.splice(all.indexOf(c), 1);
    },
    addNode: async (id, { parentId, name }) => {
      const c = find(id);
      await need(c);
      const t = name.trim();
      if (!t || t.length > COLLECTION_LIMITS.nodeName)
        throw rule(
          `분류 이름은 1~${COLLECTION_LIMITS.nodeName}자로 입력해 주세요.`,
        );
      const block = addNodeBlock(c.tree, parentId);
      if (block) throw rule(block);
      const parent = findNode(c.tree, parentId)!;
      const node: CollectionNode = {
        id: `n${c.seq++}`,
        name: t,
        depth: parent.depth + 1,
        position: parent.children.length,
        items: [],
        children: [],
      };
      parent.children.push(node);
      touch(c);
      return node;
    },
    renameNode: async (id, nodeId, name) => {
      const c = find(id);
      await need(c);
      const node = findNode(c.tree, nodeId);
      if (!node || !node.id)
        throw new ApiError("notFound", "분류를 찾을 수 없어요.");
      node.name = name.trim();
      touch(c);
      return node;
    },
    moveNode: async (id, nodeId, to) => {
      const c = find(id);
      await need(c);
      const block = moveNodeBlock(c.tree, nodeId, to.parentId);
      if (block) throw rule(block);
      c.tree = moveNode(c.tree, nodeId, to.parentId, to.index);
      touch(c);
      return detail(c);
    },
    nodeImpact: async (id, nodeId) => {
      const c = find(id);
      await need(c);
      return nodeImpact(c.tree, nodeId);
    },
    removeNode: async (id, nodeId) => {
      const c = find(id);
      await need(c);
      const strip = (n: CollectionNode): CollectionNode => ({
        ...n,
        children: n.children.filter((x) => x.id !== nodeId).map(strip),
      });
      c.tree = strip(c.tree);
      touch(c);
    },
    addItem: async (id, { serviceId, nodeId }) => {
      const c = find(id);
      await need(c);
      const b = brief(serviceId);
      const svc = SEED_SERVICES.find((s) => s.id === serviceId);
      if (!b || svc?.pub !== "public")
        throw new ApiError("notFound", "서비스를 찾을 수 없어요.");
      const flat = flattenItems(c.tree);
      if (flat.some((i) => i.service?.id === serviceId))
        throw rule("이미 이 컬렉션에 있는 서비스예요.");
      if (flat.length >= COLLECTION_LIMITS.items)
        throw rule(
          `서비스는 컬렉션당 ${COLLECTION_LIMITS.items}개까지 담을 수 있어요.`,
        );
      const node = findNode(c.tree, nodeId);
      if (!node) throw new ApiError("notFound", "분류를 찾을 수 없어요.");
      const it: CollectionItem = {
        itemId: `i${c.seq++}`,
        position: node.items.length,
        hidden: false,
        service: b,
      };
      node.items.push(it);
      touch(c);
      return it;
    },
    moveItem: async (id, itemId, to) => {
      const c = find(id);
      await need(c);
      c.tree = moveItem(c.tree, itemId, to.nodeId, to.index);
      touch(c);
      return detail(c);
    },
    removeItem: async (id, itemId) => {
      const c = find(id);
      await need(c);
      const strip = (n: CollectionNode): CollectionNode => ({
        ...n,
        items: n.items.filter((i) => i.itemId !== itemId),
        children: n.children.map(strip),
      });
      c.tree = strip(c.tree);
      touch(c);
    },
    like: async (id) => {
      const c = find(id);
      const d = await detail(c);
      if (!d.canLike)
        throw new ApiError(
          "forbidden",
          "내 컬렉션과 내 팀의 컬렉션에는 좋아요를 누를 수 없어요.",
        );
      c.likes.add(meId());
      return { liked: true, likeCount: c.likes.size };
    },
    unlike: async (id) => {
      const c = find(id);
      c.likes.delete(meId());
      return { liked: false, likeCount: c.likes.size };
    },
    save: async (id) => {
      const c = find(id);
      const d = await detail(c);
      if (!d.canSave)
        throw new ApiError(
          "forbidden",
          "내 컬렉션과 내 팀의 관리 컬렉션은 저장할 수 없어요.",
        );
      c.saves.add(meId());
      return { saved: true, saveCount: (await summary(c)).saveCount };
    },
    unsave: async (id) => {
      const c = find(id);
      c.saves.delete(meId());
      return { saved: false, saveCount: (await summary(c)).saveCount };
    },
    savedCollections: async () =>
      Promise.all(
        all
          .filter((c) => c.saves.has(meId()))
          .map(async (c) => {
            const open = c.visibility === "PUBLIC" && c.moderation === "NORMAL";
            return {
              id: c.id,
              savedAt: c.updatedAt,
              accessible: open,
              summary: open ? await summary(c) : null,
            };
          }),
      ),
    mine: async () => {
      const roles = await myTeamRoles();
      const mineList = all.filter(
        (c) =>
          c.ownerUserId === meId() ||
          (!!c.ownerTeamId && canManageTeam(roles.get(c.ownerTeamId) ?? null)),
      );
      return {
        items: await Promise.all(mineList.map(summary)),
        personalLimit: COLLECTION_LIMITS.personal,
        personalCount: mineList.filter((c) => c.ownerUserId).length,
        teamLimit: COLLECTION_LIMITS.team,
      };
    },
    ofTeam: async (teamId, p = 0) => {
      const rows = all.filter((c) => c.ownerTeamId === teamId);
      const shown: Stored[] = [];
      for (const c of rows) if (await readable(c)) shown.push(c);
      return page(await Promise.all(shown.map(summary)), p);
    },
    ofService: async (serviceId, p = 0) =>
      page(
        await Promise.all(
          publicOnes()
            .filter((c) =>
              flattenItems(c.tree).some((i) => i.service?.id === serviceId),
            )
            .map(summary),
        ),
        p,
      ),
    ofUser: async (userId, p = 0, relation = "made") => {
      const serviceIds = (n: CollectionNode): string[] => [
        ...n.items.flatMap((i) => (i.service ? [i.service.id] : [])),
        ...n.children.flatMap(serviceIds),
      ];
      const mine = (sid: string) =>
        SEED_SERVICES.some((s) => s.id === sid && s.owner === userId);
      const list = publicOnes().filter((c) =>
        relation === "included"
          ? c.ownerUserId !== userId && serviceIds(c.tree).some(mine)
          : c.ownerUserId === userId,
      );
      return page(await Promise.all(list.map(summary)), p);
    },
  };
}
