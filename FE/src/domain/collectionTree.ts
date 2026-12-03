import type { CollectionItem, CollectionNode } from "@/api/collectionTypes";

/** 컬렉션 정책 수치(정책서 4.5·4.6). 서버가 같은 한도를 검증한다 */
export const COLLECTION_LIMITS = {
  title: 50,
  summary: 100,
  description: 3000,
  nodeName: 30,
  items: 200,
  nodes: 50,
  maxDepth: 3,
  personal: 5,
  team: 10,
} as const;

/** 루트(컬렉션 바로 아래)는 id 가 null 이다 */
export const isRoot = (n: CollectionNode) => n.id === null;

export function findNode(
  root: CollectionNode,
  id: string | null,
): CollectionNode | null {
  if (id === null) return root;
  if (root.id === id) return root;
  for (const c of root.children) {
    const hit = findNode(c, id);
    if (hit) return hit;
  }
  return null;
}

/** 분류 개수(루트 제외) */
export const countNodes = (root: CollectionNode): number =>
  root.children.reduce((n, c) => n + 1 + countNodes(c), 0);

/** 노드와 모든 하위 분류에 있는 서비스 수(숨김 자리표시자 포함) */
export const countItems = (n: CollectionNode): number =>
  n.items.length + n.children.reduce((sum, c) => sum + countItems(c), 0);

/** 하위 분류 수(자기 제외) */
export const countDescendants = (n: CollectionNode): number => countNodes(n);

/** 노드 자신을 1로 센 하위 깊이 */
const height = (n: CollectionNode): number =>
  1 + Math.max(0, ...n.children.map(height));

/** 삭제 확인창에 보일 영향: 사라지는 서비스 연결 수와 하위 분류 수 */
export function nodeImpact(root: CollectionNode, id: string) {
  const node = findNode(root, id);
  return {
    serviceCount: node ? countItems(node) : 0,
    descendantNodeCount: node ? countDescendants(node) : 0,
  };
}

/**
 * 분류를 `parentId`(null 은 루트) 아래로 옮길 수 있는지. 막는 이유를 돌려주고 가능하면 null.
 * 자기 자신이나 자기 하위로는 옮길 수 없고, 옮긴 뒤 가장 깊은 분류가 3단계를 넘으면 안 된다.
 */
export function moveNodeBlock(
  root: CollectionNode,
  nodeId: string,
  parentId: string | null,
): string | null {
  const node = findNode(root, nodeId);
  const parent = findNode(root, parentId);
  if (!node || !parent) return "옮길 위치를 찾을 수 없어요.";
  if (nodeId === parentId || (parentId !== null && findNode(node, parentId)))
    return "자기 자신이나 자기 하위 분류로는 옮길 수 없어요.";
  if (parent.depth + height(node) > COLLECTION_LIMITS.maxDepth)
    return `분류는 컬렉션 아래 ${COLLECTION_LIMITS.maxDepth - 1}단계까지만 만들 수 있어요.`;
  return null;
}

/** 새 분류를 만들 수 있는지(깊이·개수). 가능하면 null */
export function addNodeBlock(
  root: CollectionNode,
  parentId: string | null,
): string | null {
  const parent = findNode(root, parentId);
  if (!parent) return "분류를 만들 위치를 찾을 수 없어요.";
  if (parent.depth + 1 > COLLECTION_LIMITS.maxDepth)
    return `분류는 컬렉션 아래 ${COLLECTION_LIMITS.maxDepth - 1}단계까지만 만들 수 있어요.`;
  if (countNodes(root) >= COLLECTION_LIMITS.nodes)
    return `분류는 컬렉션당 ${COLLECTION_LIMITS.nodes}개까지 만들 수 있어요.`;
  return null;
}

const clamp = (i: number, len: number) => Math.max(0, Math.min(i, len));

function reindex(n: CollectionNode, depth = n.depth): CollectionNode {
  return {
    ...n,
    depth,
    items: n.items.map((it, i) => ({ ...it, position: i })),
    children: n.children.map((c, i) => ({
      ...reindex(c, depth + 1),
      position: i,
    })),
  };
}

function mapNode(
  n: CollectionNode,
  f: (n: CollectionNode) => CollectionNode,
): CollectionNode {
  return f({ ...n, children: n.children.map((c) => mapNode(c, f)) });
}

/** 분류를 옮긴다(`index`는 새 부모 안의 자리). 막히면 원래 트리를 그대로 돌려준다 */
export function moveNode(
  root: CollectionNode,
  nodeId: string,
  parentId: string | null,
  index: number,
): CollectionNode {
  if (moveNodeBlock(root, nodeId, parentId)) return root;
  const node = findNode(root, nodeId)!;
  const without = mapNode(root, (n) => ({
    ...n,
    children: n.children.filter((c) => c.id !== nodeId),
  }));
  return reindex(
    mapNode(without, (n) =>
      n.id === parentId
        ? {
            ...n,
            children: (() => {
              const next = [...n.children];
              next.splice(clamp(index, next.length), 0, node);
              return next;
            })(),
          }
        : n,
    ),
    1,
  );
}

/** 서비스 항목을 다른 분류(null 은 루트)의 `index` 자리로 옮긴다 */
export function moveItem(
  root: CollectionNode,
  itemId: string,
  nodeId: string | null,
  index: number,
): CollectionNode {
  let moving: CollectionItem | undefined;
  const without = mapNode(root, (n) => {
    const hit = n.items.find((i) => i.itemId === itemId);
    if (hit) moving = hit;
    return { ...n, items: n.items.filter((i) => i.itemId !== itemId) };
  });
  if (!moving || !findNode(without, nodeId)) return root;
  const item = moving;
  return reindex(
    mapNode(without, (n) =>
      n.id === nodeId
        ? (() => {
            const items = [...n.items];
            items.splice(clamp(index, items.length), 0, item);
            return { ...n, items };
          })()
        : n,
    ),
    1,
  );
}

/** 모든 분류의 서비스 항목을 화면 순서대로 편다 */
export function flattenItems(n: CollectionNode): CollectionItem[] {
  return [...n.items, ...n.children.flatMap(flattenItems)];
}

/** 항목이 속한 분류 id(루트는 null). 없으면 undefined */
export function nodeIdOfItem(
  root: CollectionNode,
  itemId: string,
): string | null | undefined {
  if (root.items.some((i) => i.itemId === itemId)) return root.id;
  for (const c of root.children) {
    const hit = nodeIdOfItem(c, itemId);
    if (hit !== undefined) return hit;
  }
  return undefined;
}

/** 키보드·버튼 이동의 목적지: 같은 분류 안에서 위/아래, 위쪽 분류 끝/아래쪽 분류 처음으로 */
export function neighborSlot(
  root: CollectionNode,
  itemId: string,
  dir: -1 | 1,
): { nodeId: string | null; index: number } | null {
  const at = nodeIdOfItem(root, itemId);
  if (at === undefined) return null;
  const node = findNode(root, at)!;
  const i = node.items.findIndex((x) => x.itemId === itemId);
  const j = i + dir;
  if (j >= 0 && j < node.items.length) return { nodeId: at, index: j };
  return null;
}

/** 보이는(숨김이 아닌) 서비스 수 */
export const visibleItemCount = (root: CollectionNode) =>
  flattenItems(root).filter((i) => !i.hidden).length;
