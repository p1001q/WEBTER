import type { Folder } from "@/api/folderTypes";

/** 트리를 위에서 아래 순서로 펴고, 각 폴더의 경로("상위 / 하위")를 함께 준다 */
export function flatFolders(
  folders: Folder[],
  prefix = "",
): { folder: Folder; path: string }[] {
  return folders.flatMap((f) => {
    const path = prefix ? `${prefix} / ${f.name}` : f.name;
    return [{ folder: f, path }, ...flatFolders(f.children, path)];
  });
}

export function findFolder(folders: Folder[], id: string): Folder | null {
  for (const f of folders) {
    if (f.id === id) return f;
    const inner = findFolder(f.children, id);
    if (inner) return inner;
  }
  return null;
}

/** 폴더 자신과 모든 하위 폴더의 id */
export function subtreeIds(folder: Folder): Set<string> {
  const ids = new Set([folder.id]);
  for (const c of folder.children) for (const id of subtreeIds(c)) ids.add(id);
  return ids;
}

/** 폴더 자신을 1로 센 하위 높이 */
export function height(folder: Folder): number {
  return 1 + Math.max(0, ...folder.children.map(height));
}

/** 같은 상위 안에서의 위치를 알기 위해 폴더의 상위 목록을 찾는다 */
export function siblingsOf(folders: Folder[], id: string): Folder[] | null {
  if (folders.some((f) => f.id === id)) return folders;
  for (const f of folders) {
    const inner = siblingsOf(f.children, id);
    if (inner) return inner;
  }
  return null;
}

export function parentIdOf(
  folders: Folder[],
  id: string,
  parent: string | null = null,
): string | null | undefined {
  for (const f of folders) {
    if (f.id === id) return parent;
    const inner = parentIdOf(f.children, id, f.id);
    if (inner !== undefined) return inner;
  }
  return undefined;
}
