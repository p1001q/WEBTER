import { deleteJson, getJson, postJson, putJson } from "../auth/http";
import type { CollectionApi } from "../collectionTypes";

const e = encodeURIComponent;
const base = (id: string) => `/api/collections/${e(id)}`;

/** 컬렉션 API(계약 3장)를 서버에 요청한다 */
export const realCollectionApi: CollectionApi = {
  list: (sort, q, page = 0, owner) =>
    getJson(
      `/api/collections?sort=${sort}&q=${e(q)}&page=${page}&size=24${owner ? `&owner=${owner}` : ""}`,
    ),
  get: (id) => getJson(base(id)),
  create: (input) => postJson("/api/collections", input),
  update: (id, input) => putJson(base(id), input),
  setVisibility: (id, visibility) =>
    putJson(`${base(id)}/visibility`, { visibility }),
  remove: async (id) => {
    await deleteJson(base(id));
  },
  addNode: (id, input) => postJson(`${base(id)}/nodes`, input),
  renameNode: (id, nodeId, name) =>
    putJson(`${base(id)}/nodes/${e(nodeId)}`, { name }),
  moveNode: (id, nodeId, to) =>
    postJson(`${base(id)}/nodes/${e(nodeId)}/move`, to),
  nodeImpact: (id, nodeId) => getJson(`${base(id)}/nodes/${e(nodeId)}/impact`),
  removeNode: async (id, nodeId) => {
    await deleteJson(`${base(id)}/nodes/${e(nodeId)}`);
  },
  addItem: (id, input) => postJson(`${base(id)}/items`, input),
  moveItem: (id, itemId, to) =>
    postJson(`${base(id)}/items/${e(itemId)}/move`, to),
  removeItem: async (id, itemId) => {
    await deleteJson(`${base(id)}/items/${e(itemId)}`);
  },
  like: (id) => putJson(`${base(id)}/like`),
  unlike: (id) => deleteJson(`${base(id)}/like`),
  save: (id) => putJson(`${base(id)}/save`),
  unsave: (id) => deleteJson(`${base(id)}/save`),
  savedCollections: () => getJson("/api/users/me/saved-collections"),
  mine: () => getJson("/api/users/me/collections"),
  ofTeam: (teamId, page = 0) =>
    getJson(`/api/teams/${e(teamId)}/collections?page=${page}&size=24`),
  ofService: (serviceId, page = 0) =>
    getJson(`/api/services/${e(serviceId)}/collections?page=${page}&size=24`),
  ofUser: (userId, page = 0, relation = "made") =>
    getJson(
      `/api/users/${e(userId)}/collections?relation=${relation}&page=${page}&size=24`,
    ),
};
