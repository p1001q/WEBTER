// 모음터 분류 트리 규칙(깊이·이동·삭제 영향·정렬)과 목업 저장소의 한도·권한을 확인한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const tree = h.load("domain/collectionTree.ts");
const { createCollectionMock } = h.load("api/mock/collectionMock.ts");

const it = (n) => ({
  itemId: `i${n}`,
  position: 0,
  hidden: false,
  service: { id: `s${n}` },
});
const node = (id, depth, items = [], children = []) => ({
  id,
  name: id,
  depth,
  position: 0,
  items,
  children,
});
const sample = () => ({
  id: null,
  name: null,
  depth: 1,
  position: 0,
  items: [it(1), it(2)],
  children: [
    node("a", 2, [it(3)], [node("a1", 3, [it(4)])]),
    node("b", 2, [it(5)]),
  ],
});

test("삭제 영향: 하위 분류와 서비스 수를 센다", () => {
  assert.deepEqual(tree.nodeImpact(sample(), "a"), {
    serviceCount: 2,
    descendantNodeCount: 1,
  });
  assert.deepEqual(tree.nodeImpact(sample(), "b"), {
    serviceCount: 1,
    descendantNodeCount: 0,
  });
  assert.equal(tree.countNodes(sample()), 3);
  assert.equal(tree.countItems(sample()), 5);
});

test("분류 이동: 자기·자기 하위·깊이 초과는 막는다", () => {
  const t = sample();
  assert.match(tree.moveNodeBlock(t, "a", "a"), /자기 자신/);
  assert.match(tree.moveNodeBlock(t, "a", "a1"), /자기 자신/);
  // a(하위 a1 포함 높이 2)를 b(깊이 2) 아래로 옮기면 4단계가 된다
  assert.match(tree.moveNodeBlock(t, "a", "b"), /2단계까지/);
  // 하위가 없는 분류는 옮길 수 있다
  assert.equal(tree.moveNodeBlock(t, "b", "a"), null);
  assert.equal(tree.moveNodeBlock(t, "a1", null), null);
  assert.match(tree.addNodeBlock(t, "a1"), /2단계까지/);
  assert.equal(tree.addNodeBlock(t, "b"), null);
});

test("분류 이동 결과의 깊이와 순서를 다시 매긴다", () => {
  const moved = tree.moveNode(sample(), "b", "a", 0);
  const a = tree.findNode(moved, "a");
  assert.deepEqual(
    a.children.map((c) => [c.id, c.depth, c.position]),
    [
      ["b", 3, 0],
      ["a1", 3, 1],
    ],
  );
  assert.equal(moved.children.length, 1);
  // 막히는 이동은 트리를 바꾸지 않는다
  const t = sample();
  assert.equal(tree.moveNode(t, "a", "a1", 0), t);
});

test("서비스 이동: 분류를 건너 옮기고 위치를 다시 매기며 버튼 이동 목적지를 구한다", () => {
  const moved = tree.moveItem(sample(), "i1", "b", 0);
  assert.deepEqual(
    moved.items.map((i) => i.itemId),
    ["i2"],
  );
  assert.deepEqual(
    tree.findNode(moved, "b").items.map((i) => [i.itemId, i.position]),
    [
      ["i1", 0],
      ["i5", 1],
    ],
  );
  assert.deepEqual(tree.neighborSlot(sample(), "i2", -1), {
    nodeId: null,
    index: 0,
  });
  assert.equal(tree.neighborSlot(sample(), "i1", -1), null);
  assert.equal(tree.nodeIdOfItem(sample(), "i4"), "a1");
  assert.equal(tree.nodeIdOfItem(sample(), "none"), undefined);
  assert.deepEqual(
    tree.flattenItems(sample()).map((i) => i.itemId),
    ["i1", "i2", "i3", "i4", "i5"],
  );
});

const input = (title = "새 모음터") => ({
  title,
  summary: "소개",
  description: "",
  coverImageUrl: null,
  visibility: "PRIVATE",
  ownership: { type: "PERSONAL" },
});

test("목업: 개인 모음터는 5개까지, 입력 길이와 최초 공개 조건을 검사한다", async () => {
  const api = createCollectionMock();
  await assert.rejects(api.create(input("")), /제목/);
  await assert.rejects(
    api.create({ ...input(), visibility: "PUBLIC" }),
    /1개 이상/,
  );
  // 시드에 개인 모음터가 1개 있다
  for (let i = 0; i < 4; i++) await api.create(input(`m${i}`));
  await assert.rejects(api.create(input("초과")), /5개까지/);
  const mine = await api.mine();
  assert.equal(mine.personalCount, 5);
  assert.equal(mine.personalLimit, 5);
});

test("목업: 서비스 추가·중복·분류·최초 공개·삭제", async () => {
  const api = createCollectionMock();
  const c = await api.create(input("공개 대기"));
  await assert.rejects(api.setVisibility(c.id, "PUBLIC"), /1개 이상/);
  const n = await api.addNode(c.id, { parentId: null, name: "분류" });
  const first = await api.addItem(c.id, { serviceId: "s01", nodeId: n.id });
  await assert.rejects(
    api.addItem(c.id, { serviceId: "s01", nodeId: null }),
    /이미/,
  );
  const pub = await api.setVisibility(c.id, "PUBLIC");
  assert.equal(pub.visibility, "PUBLIC");
  assert.equal(pub.manage.totalItemCount, 1);
  assert.deepEqual(await api.nodeImpact(c.id, n.id), {
    serviceCount: 1,
    descendantNodeCount: 0,
  });
  const moved = await api.moveItem(c.id, first.itemId, {
    nodeId: null,
    index: 0,
  });
  assert.equal(moved.tree.items.length, 1);
  await api.removeNode(c.id, n.id);
  await api.remove(c.id);
  await assert.rejects(api.get(c.id), /찾을 수 없어요/);
});

test("목업: 좋아요는 자기 모음터·소속 팀 모음터에는 불가, 외부 모음터는 가능하다", async () => {
  const api = createCollectionMock();
  const mine = await api.get("1");
  assert.equal(mine.canLike, false);
  await assert.rejects(api.like("1"), /좋아요를 누를 수 없어요/);
  const team = await api.get("2");
  assert.equal(team.canLike, false);
  const other = await api.create({
    ...input("다른 사람"),
    ownership: { type: "PERSONAL" },
  });
  assert.equal(other.canLike, false);
  const list = await api.list("POPULAR", "");
  assert.ok(list.items.length >= 2);
  assert.ok(list.items[0].likeCount >= list.items[1].likeCount);
});
