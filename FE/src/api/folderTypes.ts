/* 개인 저장 폴더·폴더→컬렉션 복사 API의 값 모양(정책 P1-Q036~060). 서버 응답과 같다. */
import type { CollectionDetail, CollectionVisibility } from "./collectionTypes";

export const FOLDER_LIMITS = { count: 100, depth: 3, name: 30 } as const;

export interface Folder {
  id: string;
  name: string;
  /** 최상위가 1, 최대 3 */
  depth: number;
  position: number;
  /** 이 폴더에 직접 담긴 서비스 수(하위 폴더 제외) */
  serviceCount: number;
  children: Folder[];
}

/** 폴더 트리와 시스템 목록(전체·미분류)의 수 */
export interface FolderOverview {
  folders: Folder[];
  totalSaved: number;
  unclassified: number;
  folderCount: number;
  folderLimit: number;
  maxDepth: number;
  nameMax: number;
}

export interface FolderItem {
  serviceId: string;
  savedAt: string;
  name: string;
  /** PUBLIC·TEMP_HIDDEN·HIDDEN. 공개가 아니어도 이름과 상태로 보여 저장 해제할 수 있다 */
  visibility: string;
  folderIds: string[];
  position: number;
}

export type FolderScope =
  { type: "ALL" } | { type: "UNCLASSIFIED" } | { type: "FOLDER"; id: string };

export type FolderSort = "LATEST" | "OLDEST" | "MANUAL";

export interface FolderImpact {
  descendantFolderCount: number;
  serviceLinkCount: number;
}

export interface CopyPreview {
  includedServiceCount: number;
  excludedPrivateCount: number;
  duplicateCount: number;
  nodeCount: number;
  depth: number;
  personalCollectionCount: number;
  personalCollectionLimit: number;
  itemLimit: number;
  nodeLimit: number;
  /** COLLECTION_LIMIT·ITEM_LIMIT·NODE_LIMIT·DEPTH_LIMIT. 비어 있어야 복사할 수 있다 */
  violations: string[];
  canCopy: boolean;
}

export interface CopyInput {
  title: string;
  summary: string;
  description: string;
  visibility: CollectionVisibility;
}

export interface CopyResult {
  collection: CollectionDetail;
  report: CopyPreview;
}

export interface FolderApi {
  overview(): Promise<FolderOverview>;
  items(scope: FolderScope, sort: FolderSort): Promise<FolderItem[]>;
  create(input: { parentId: string | null; name: string }): Promise<Folder>;
  rename(id: string, name: string): Promise<Folder>;
  move(
    id: string,
    to: { parentId: string | null; index: number },
  ): Promise<FolderOverview>;
  impact(id: string): Promise<FolderImpact>;
  remove(id: string): Promise<void>;
  addItem(id: string, serviceId: string): Promise<void>;
  removeItem(id: string, serviceId: string): Promise<void>;
  moveItem(id: string, serviceId: string, index: number): Promise<void>;
  /** 한 서비스가 속할 폴더를 한 번에 정한다. 빈 목록이면 미분류 */
  assign(serviceId: string, folderIds: string[]): Promise<string[]>;
  copyPreview(id: string): Promise<CopyPreview>;
  copyToCollection(id: string, input: CopyInput): Promise<CopyResult>;
}
