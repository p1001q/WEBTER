import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const { toServiceInput, keepExistingAssets, buildPreviewService } = h.load(
  "app/(main)/services/_components/serviceFormMapping.ts",
);
const { EMPTY_FORM } = h.load(
  "app/(main)/services/_components/serviceFormState.ts",
);

const form = (over = {}) => ({
  ...EMPTY_FORM,
  name: " 이름 ",
  tagline: " 소개 ",
  url: " https://a.example ",
  cats: ["play"],
  type: "web",
  devices: ["pc"],
  price: "free",
  desc: " 설명 ",
  langs: [],
  agree: true,
  ...over,
});

test("폼 값을 다듬어 서버 입력으로 바꾸고 언어를 비우면 한국어로 둔다", () => {
  const d = toServiceInput(form(), { editing: false });
  assert.deepEqual(
    [d.name, d.tagline, d.url, d.desc, d.langs],
    ["이름", "소개", "https://a.example", "설명", ["ko"]],
  );
  assert.equal(d.github, null);
  assert.equal(d.previews, null);
  assert.equal(d.hasIcon, false);
});

test("소유 주체는 등록할 때만 보내고 수정에서는 보내지 않는다", () => {
  assert.deepEqual(
    toServiceInput(form({ owner: "solo" }), { editing: false }).ownership,
    { type: "PERSONAL" },
  );
  const team = toServiceInput(form({ owner: "team", teamChoice: "7" }), {
    editing: false,
  });
  assert.deepEqual(team.ownership, { type: "TEAM", teamId: "7" });
  const created = toServiceInput(
    form({
      owner: "team",
      teamChoice: "new",
      newTeamName: " 새팀 ",
      newTeamHandle: "NewTeam",
    }),
    { editing: false },
  ).ownership;
  assert.equal(created.type, "NEW_TEAM");
  assert.equal(created.team.name, "새팀");
  assert.equal(created.team.publicId, "newteam");
  assert.equal(
    "ownership" in toServiceInput(form({ owner: "team" }), { editing: true }),
    false,
  );
});

test("미리보기 이미지가 있으면 비율·맞춤·개수를 함께 보낸다", () => {
  const d = toServiceInput(form({ pv: ["a", "b"], pvRatio: "port" }), {
    editing: false,
    draftRevision: "r1",
  });
  assert.deepEqual(d.previews, {
    ratio: "port",
    fit: "cover",
    count: 2,
    imgs: ["a", "b"],
  });
  assert.equal(d.registrationDraftRevision, "r1");
});

test("수정에서 이미지를 건드리지 않으면 서버에 있던 표시를 이어 가고 지우면 없앤다", () => {
  const src = {
    iconImg: null,
    hasIcon: true,
    thumbImg: "t",
    hasThumb: true,
    previews: { ratio: "land", fit: "cover", count: 2 },
  };
  const data = toServiceInput(form(), { editing: true });
  const keep = keepExistingAssets(form(), src, data);
  assert.equal(keep.hasIcon, true);
  assert.equal(keep.hasThumb, false);
  assert.deepEqual(keep.previews, { ratio: "land", fit: "cover", count: 2 });
  assert.equal(
    keepExistingAssets(form({ iconImg: "x" }), src, data).hasIcon,
    true,
  );
});

test("미리보기는 비어 있는 칸에 안내 문구를 쓰고 새 팀·내 팀을 구분한다", () => {
  const empty = buildPreviewService({ ...EMPTY_FORM }, undefined, []);
  assert.equal(empty.name, "서비스 이름");
  assert.deepEqual(empty.cats, ["etc"]);
  const t = buildPreviewService(
    form({
      owner: "team",
      teamChoice: "new",
      newTeamName: "",
      newTeamHandle: "",
    }),
    undefined,
    [],
  );
  assert.equal(t.team.name, "새 팀");
  const mine = buildPreviewService(
    form({ owner: "team", teamChoice: "3" }),
    undefined,
    [
      {
        id: "3",
        name: "내 팀",
        publicId: "my",
        avatarUrl: null,
        moderated: false,
      },
    ],
  );
  assert.equal(mine.team.name, "내 팀");
});
