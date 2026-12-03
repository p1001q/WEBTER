// 개인 저장 폴더 API 요청 경로, 폴더 트리 계산, 컬렉션 저장 목업 규칙을 확인한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const calls = [];
const h = harness({
  "../auth/http": {
    getJson: async (p) => (calls.push(["GET", p]), {}),
    postJson: async (p, b) => (calls.push(["POST", p, b]), {}),
    putJson: async (p, b) => (calls.push(["PUT", p, b]), []),
    deleteJson: async (p) => (calls.push(["DELETE", p]), {}),
  },
});
const { realFolderApi } = h.load("api/real/folderApi.ts");
const tree = h.load("app/(main)/mypage/_components/folderTree.ts");

const f = (id, depth, children = []) => ({
  id,
  name: `폴더${id}`,
  depth,
  position: 0,
  serviceCount: 0,
  children,
});
const sample = () => [
  f("1", 1, [f("2", 2, [f("3", 3)]), f("4", 2)]),
  f("5", 1),
];

test("폴더 API는 서버 경로와 숫자 id로 요청한다", async () => {
  calls.length = 0;
  await realFolderApi.items({ type: "FOLDER", id: "7" }, "MANUAL");
  await realFolderApi.items({ type: "UNCLASSIFIED" }, "LATEST");
  await realFolderApi.addItem("7", "42");
  await realFolderApi.assign("42", ["1", "2"]);
  await realFolderApi.move("7", { parentId: null, index: 0 });
  await realFolderApi.copyToCollection("7", {
    title: "t",
    summary: "s",
    description: "",
    visibility: "PRIVATE",
  });
  await realFolderApi.remove("7");
  assert.deepEqual(calls, [
    ["GET", "/api/users/me/folders/items?scope=FOLDER&sort=MANUAL&folderId=7"],
    ["GET", "/api/users/me/folders/items?scope=UNCLASSIFIED&sort=LATEST"],
    ["POST", "/api/users/me/folders/7/items", { serviceId: 42 }],
    ["PUT", "/api/users/me/folders/services/42", { folderIds: [1, 2] }],
    ["POST", "/api/users/me/folders/7/move", { parentId: null, index: 0 }],
    [
      "POST",
      "/api/users/me/folders/7/copy-to-collection",
      { title: "t", summary: "s", description: "", visibility: "PRIVATE" },
    ],
    ["DELETE", "/api/users/me/folders/7"],
  ]);
});

test("폴더 트리 계산: 경로·하위 집합·높이·형제", () => {
  const t = sample();
  assert.deepEqual(
    tree.flatFolders(t).map((x) => x.path),
    [
      "폴더1",
      "폴더1 / 폴더2",
      "폴더1 / 폴더2 / 폴더3",
      "폴더1 / 폴더4",
      "폴더5",
    ],
  );
  assert.deepEqual([...tree.subtreeIds(t[0])].sort(), ["1", "2", "3", "4"]);
  assert.equal(tree.height(t[0]), 3);
  assert.equal(tree.height(t[1]), 1);
  assert.equal(tree.findFolder(t, "3")?.name, "폴더3");
  assert.equal(tree.findFolder(t, "99"), null);
  assert.equal(tree.parentIdOf(t, "3"), "2");
  assert.equal(tree.parentIdOf(t, "5"), null);
  assert.equal(tree.parentIdOf(t, "99"), undefined);
  assert.deepEqual(
    tree.siblingsOf(t, "4").map((x) => x.id),
    ["2", "4"],
  );
});

test("컬렉션 저장 목업: 내 컬렉션은 저장할 수 없고 저장 목록은 따로 모인다", async () => {
  const { createCollectionMock } = h.load("api/mock/collectionMock.ts");
  // 컬렉션 소유자는 저장할 수 없고, 다른 회원은 저장·해제할 수 있다
  const owner = createCollectionMock();
  const mine = (await owner.list("LATEST", "")).items.find(
    (c) => c.owner?.id === "u_me",
  );
  assert.ok(mine);
  assert.equal((await owner.get(mine.id)).canSave, false);
  await assert.rejects(owner.save(mine.id));
  const api = createCollectionMock(() => "u_stranger");
  const target = await api.get(mine.id);
  assert.equal(target.canSave, true);
  const before = target.saveCount;
  const r = await api.save(target.id);
  assert.equal(r.saved, true);
  assert.equal(r.saveCount, before + 1);
  assert.equal((await api.get(target.id)).saved, true);
  assert.equal((await api.savedCollections()).length, 1);
  await api.unsave(target.id);
  assert.equal((await api.savedCollections()).length, 0);
});
