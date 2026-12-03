import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import type { FolderApi } from "../folderTypes";

const e = encodeURIComponent;
const base = "/api/users/me/folders";

/** 개인 저장 폴더 API를 서버에 요청한다 */
export const realFolderApi: FolderApi = {
  overview: () => getJson(base),
  items: (scope, sort) => {
    const q = new URLSearchParams({ scope: scope.type, sort });
    if (scope.type === "FOLDER") q.set("folderId", scope.id);
    return getJson(`${base}/items?${q}`);
  },
  create: (input) => postJson(base, input),
  rename: (id, name) => putJson(`${base}/${e(id)}`, { name }),
  move: (id, to) => postJson(`${base}/${e(id)}/move`, to),
  impact: (id) => getJson(`${base}/${e(id)}/impact`),
  remove: async (id) => {
    await deleteJson(`${base}/${e(id)}`);
  },
  addItem: async (id, serviceId) => {
    await postJson(`${base}/${e(id)}/items`, { serviceId: Number(serviceId) });
  },
  removeItem: async (id, serviceId) => {
    await deleteJson(`${base}/${e(id)}/items/${e(serviceId)}`);
  },
  moveItem: async (id, serviceId, index) => {
    await postJson(`${base}/${e(id)}/items/${e(serviceId)}/move`, { index });
  },
  assign: (serviceId, folderIds) =>
    putJson(`${base}/services/${e(serviceId)}`, {
      folderIds: folderIds.map(Number),
    }),
  copyPreview: (id) => getJson(`${base}/${e(id)}/copy-preview`),
  copyToCollection: (id, input) =>
    postJson(`${base}/${e(id)}/copy-to-collection`, input),
};
