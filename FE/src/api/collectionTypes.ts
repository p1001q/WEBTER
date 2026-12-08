/* 컬렉션 API 계약(p0-1-api-contract.md 3장)의 값 모양. 실제 서버와 목업이 같은 모양을 쓴다. */
import type { Page, TeamRef, UserRef } from "./teamTypes";

export type CollectionVisibility = "PUBLIC" | "PRIVATE";
export type CollectionModeration = "NORMAL" | "TEMP_HIDDEN" | "HIDDEN";

/** 소유 주체: 개인이면 owner, 팀이면 team 중 하나만 값이 있다 */
export interface CollectionMaker {
  owner: UserRef | null;
  team: TeamRef | null;
}

export interface CollectionSummary extends CollectionMaker {
  id: string;
  title: string;
  summary: string;
  coverImageUrl: string | null;
  visibility: CollectionVisibility;
  moderation: CollectionModeration;
  /** 공개 응답에서는 보이는(공개·정상) 서비스 수 */
  serviceCount: number;
  /** 관리자(소유자·팀 OWNER·ADMIN)에게만 있다. 숨김 서비스까지 센 수 */
  totalItemCount?: number;
  likeCount: number;
  /** 공식 저장 수(소유 주체 쪽 저장은 제외) */
  saveCount: number;
  createdAt: string;
  updatedAt: string;
  /** 개인 소유자의 프로필 이미지(비공개 회원·팀·없으면 null) */
  ownerAvatarUrl?: string | null;
  /** 조회한 회원 기준 상태. 비로그인이면 모두 false 다 */
  liked?: boolean;
  saved?: boolean;
  canLike?: boolean;
  canSave?: boolean;
}

export interface ServiceBrief extends CollectionMaker {
  createdAt?: string;
  likes?: number;
  categories?: string[];
  id: string;
  name: string;
  tagline: string;
  iconUrl: string | null;
  thumbnailUrl: string | null;
  availability: "AVAILABLE" | "UNAVAILABLE";
}

export interface CollectionItem {
  itemId: string;
  position: number;
  /** 비공개·운영진 임시 비공개 서비스. 관리자에게는 service 없이 자리표시자로 온다 */
  hidden: boolean;
  service: ServiceBrief | null;
}

/** 컬렉션 바로 아래(루트, id·name 없음, 1단계)와 분류(2~3단계) */
export interface CollectionNode {
  id: string | null;
  name: string | null;
  depth: number;
  position: number;
  items: CollectionItem[];
  children: CollectionNode[];
}

export interface CollectionManage {
  totalItemCount: number;
  itemLimit: number;
  nodeCount: number;
  nodeLimit: number;
  maxDepth: number;
  canEditVisibility: boolean;
}

export interface CollectionDetail extends CollectionSummary {
  description: string;
  firstPublishedAt: string | null;
  liked: boolean;
  canLike: boolean;
  /** 내가 저장했는지 */
  saved: boolean;
  /** 로그인한 회원이 이 컬렉션을 저장할 수 있는지(개인 소유자·팀 소유자·관리자는 불가) */
  canSave: boolean;
  manage: CollectionManage | null;
  tree: CollectionNode;
}

export interface CollectionInput {
  title: string;
  summary: string;
  description: string;
  coverImageUrl: string | null;
}

export type CollectionOwnership =
  { type: "PERSONAL" } | { type: "TEAM"; teamId: string };

export interface MyCollections {
  items: CollectionSummary[];
  personalLimit: number;
  personalCount: number;
  teamLimit: number;
}

/** 내가 저장한 컬렉션. 비공개·운영 숨김이면 접근이 제한돼 summary 없이 저장 해제만 할 수 있다 */
export interface SavedCollection {
  id: string;
  savedAt: string;
  accessible: boolean;
  summary: CollectionSummary | null;
}

export type CollectionSort = "LATEST" | "OLDEST" | "POPULAR";

export interface CollectionApi {
  list(
    sort: CollectionSort,
    q: string,
    page?: number,
    /** USER: 개인이 만든 컬렉션, TEAM: 팀이 만든 컬렉션(비우면 모두) */
    owner?: "USER" | "TEAM",
  ): Promise<Page<CollectionSummary>>;
  get(id: string): Promise<CollectionDetail>;
  create(
    input: CollectionInput & {
      visibility: CollectionVisibility;
      ownership: CollectionOwnership;
    },
  ): Promise<CollectionDetail>;
  update(id: string, input: CollectionInput): Promise<CollectionDetail>;
  setVisibility(
    id: string,
    visibility: CollectionVisibility,
  ): Promise<CollectionDetail>;
  remove(id: string): Promise<void>;
  addNode(
    id: string,
    input: { parentId: string | null; name: string },
  ): Promise<CollectionNode>;
  renameNode(id: string, nodeId: string, name: string): Promise<CollectionNode>;
  moveNode(
    id: string,
    nodeId: string,
    to: { parentId: string | null; index: number },
  ): Promise<CollectionDetail>;
  nodeImpact(
    id: string,
    nodeId: string,
  ): Promise<{ serviceCount: number; descendantNodeCount: number }>;
  removeNode(id: string, nodeId: string): Promise<void>;
  addItem(
    id: string,
    input: { serviceId: string; nodeId: string | null },
  ): Promise<CollectionItem>;
  moveItem(
    id: string,
    itemId: string,
    to: { nodeId: string | null; index: number },
  ): Promise<CollectionDetail>;
  removeItem(id: string, itemId: string): Promise<void>;
  like(id: string): Promise<{ liked: boolean; likeCount: number }>;
  unlike(id: string): Promise<{ liked: boolean; likeCount: number }>;
  save(id: string): Promise<{ saved: boolean; saveCount: number }>;
  unsave(id: string): Promise<{ saved: boolean; saveCount: number }>;
  savedCollections(): Promise<SavedCollection[]>;
  mine(): Promise<MyCollections>;
  ofTeam(teamId: string, page?: number): Promise<Page<CollectionSummary>>;
  /** made: 회원(과 회원이 관리하는 팀)이 만든 컬렉션, included: 회원의 서비스가 담긴 다른 쪽의 컬렉션 */
  ofUser(
    userId: string,
    page?: number,
    relation?: "made" | "included",
  ): Promise<Page<CollectionSummary>>;
  /** 이 서비스를 담은 공개·정상 컬렉션 */
  ofService(serviceId: string, page?: number): Promise<Page<CollectionSummary>>;
}
