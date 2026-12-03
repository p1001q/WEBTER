import assert from "node:assert/strict";
import { test } from "node:test";
import { harness, nodes, text } from "./helpers/uiHarness.mjs";

const { makersOf, makerToUser, mapService, ymd } = harness().load(
  "api/real/serviceApi.ts",
);

const backend = (over = {}) => ({
  id: "7",
  name: "타이머",
  tagline: "집중 타이머",
  description: "## 소개",
  url: "https://timer.example.test",
  githubUrl: null,
  owner: { id: "u-1", username: "maker_one", nickname: "제작자" },
  team: null,
  viewer: null,
  createdAt: "2026-11-09T16:30:00Z",
  categories: ["TOOLS", "CREATIVE"],
  tags: ["타이머"],
  projectType: "COMMERCIAL",
  devices: ["PC", "MOBILE"],
  priceType: "FREEMIUM",
  languages: ["KO", "EN"],
  availability: "UNAVAILABLE",
  unavailableReason: "점검 중",
  visibility: "TEMP_HIDDEN",
  hiddenReason: "신고 누적",
  iconUrl: null,
  thumbnailUrl: null,
  previewRatio: "PORTRAIT",
  previewFit: "CONTAIN",
  previewImages: [],
  allowGuestReviews: true,
  allowAnonymousReviews: false,
  allowAnonymousComments: true,
  views: 10,
  clicks: 4,
  likes: 3,
  saves: 2,
  reviews: { up: 5, down: 1, none: 2 },
  scores: { threeDays: 6, week: 9, month: 12 },
  versions: [
    {
      id: "3",
      version: "v1.0",
      title: "첫 공개",
      content: "내용",
      createdAt: "2026-11-09T16:30:00Z",
    },
  ],
  ...over,
});

const teamRef = {
  id: "5",
  publicId: "webter.crew",
  name: "웹터 제작단",
  avatarUrl: null,
  moderated: false,
};

function detail(t, over) {
  const response = backend({ visibility: "PUBLIC", ...over });
  const service = mapService(response);
  const wt = {
    svc: () => service,
    users: Object.fromEntries(makersOf(response).map((u) => [u.id, u])),
    agg: () => ({ up: 0, down: 0, none: 0 }),
    comments: [],
    publicServices: [],
    myTeamIds: new Set(),
    countView() {},
  };
  const h = harness({
    "@/api/auth/config": { realAuth: true },
    "@/providers/context": { useWt: () => wt },
    "./ServiceOverview": { ServiceOverview: "ServiceOverview" },
    "./ServiceVersions": { ServiceVersions: "ServiceVersions" },
  });
  t.after(() => h.dispose());
  const { ServiceDetailScreen } = h.load(
    "app/(main)/services/[id]/_components/ServiceDetailScreen.tsx",
  );
  return {
    service,
    wt,
    tree: h.render(ServiceDetailScreen, { id: service.id }),
  };
}

test("서비스 상세의 제작자 카드는 서비스를 넘겨 개인·팀을 구분해 그린다", (t) => {
  const { service, tree } = detail(t, { owner: null, team: teamRef });
  const card = nodes(
    tree,
    (n) => n.props?.["data-component"] === "maker-card",
  )[0];
  const body = nodes(card, (n) => n.type === "MakerCardBody")[0];
  assert.equal(body.props.s, service);
  assert.equal(service.owner, "");
  assert.equal(service.team.name, "웹터 제작단");
  assert.match(text(card), /제작자/);
});

test("제작자 카드: 개인은 프로필, 팀은 팀 프로필로 연결하고 제재된 팀은 연결하지 않는다", (t) => {
  const make = (service, users = {}) => {
    const wt = { users };
    const h = harness({ "@/providers/context": { useWt: () => wt } });
    t.after(() => h.dispose());
    const { MakerCardBody, MakerLink } = h.load(
      "components/service/MakerLink.tsx",
    );
    return {
      card: h.render(MakerCardBody, { s: service }),
      line: h.render(MakerLink, { s: service }),
    };
  };
  const personal = mapService(backend());
  const owner = makerToUser(backend().owner);
  const p = make(personal, { "u-1": owner });
  assert.equal(
    nodes(p.card, (n) => n.props?.to === "profile").every(
      (n) => n.props.params.id === "u-1",
    ),
    true,
  );
  const teamService = mapService(backend({ owner: null, team: teamRef }));
  const t1 = make(teamService);
  assert.deepEqual(
    nodes(t1.card, (n) => n.props?.to === "team").map((n) => n.props.params.id),
    ["5"],
  );
  // 하단은 팀 프로필 이동이 아니라 팀 구성원 아코디언 버튼이다
  assert.equal(
    nodes(
      t1.card,
      (n) =>
        typeof n.type === "function" && n.type.name === "TeamMembersAccordion",
    ).length,
    1,
  );
  assert.match(text(t1.card), /@webter\.crew/);
  assert.match(text(t1.line), /웹터 제작단/);
  const hidden = mapService(
    backend({
      owner: null,
      team: {
        id: "6",
        publicId: null,
        name: "비공개된 팀",
        avatarUrl: null,
        moderated: true,
      },
    }),
  );
  const t2 = make(hidden);
  assert.equal(nodes(t2.card, (n) => n.props?.to === "team").length, 0);
  assert.equal(nodes(t2.line, (n) => n.props?.to === "team").length, 0);
  assert.match(text(t2.card), /비공개된 팀/);
  assert.doesNotMatch(text(t2.card), /@/);
});

test("서버 서비스를 화면용 서비스로 바꾼다(코드값·집계·상태)", () => {
  const s = mapService(backend());
  assert.equal(s.id, "7");
  assert.equal(s.owner, "u-1");
  assert.equal(s.viewer, null);
  assert.deepEqual(s.cats, ["tools", "creative"]);
  assert.equal(s.type, "pro");
  assert.equal(s.price, "partial");
  assert.deepEqual(s.devices, ["pc", "mobile"]);
  assert.deepEqual(s.langs, ["ko", "en"]);
  assert.equal(s.team, null);
  assert.equal(s.use, "stop");
  assert.equal(s.stopReason, "점검 중");
  assert.equal(s.pub, "temp");
  assert.equal(s.pubReason, "신고 누적");
  assert.deepEqual(s.rv, { up: 5, down: 1, none: 2 });
  assert.deepEqual(s.sc, [6, 9, 12, 0]);
  assert.equal(s.allowGuest, true);
  assert.equal(s.allowAnon, false);
  assert.equal(s.allowAnonComment, true);
  assert.deepEqual(s.versions, [
    {
      id: "3",
      ver: "v1.0",
      title: "첫 공개",
      body: "내용",
      date: "2026-11-10",
    },
  ]);
});

test("상세는 소개 다음 리뷰를 기본 표시하고 댓글로 바꿔도 소개를 유지한다", (t) => {
  const response = backend({ visibility: "PUBLIC" });
  const service = mapService(response);
  const wt = {
    svc: () => service,
    users: Object.fromEntries(makersOf(response).map((u) => [u.id, u])),
    agg: () => ({ up: 0, down: 0, none: 0 }),
    comments: [],
    publicServices: [],
    countView() {},
  };
  const h = harness({
    "@/api/auth/config": { realAuth: true },
    "@/providers/context": { useWt: () => wt },
    "./ServiceOverview": { ServiceOverview: "ServiceOverview" },
    "./ServiceVersions": { ServiceVersions: "ServiceVersions" },
    "./ServiceIntroduction": { ServiceIntroduction: "ServiceIntroduction" },
  });
  t.after(() => h.dispose());
  const { ServiceDetailScreen } = h.load(
    "app/(main)/services/[id]/_components/ServiceDetailScreen.tsx",
  );
  const tree = h.render(ServiceDetailScreen, { id: service.id });
  const tabs = nodes(tree, (n) => n.type === "Tabs")[0];
  assert.equal(tabs.props.value, "reviews");
  assert.deepEqual(
    tabs.props.items.map(([key]) => key),
    ["reviews", "comments", "reflections"],
  );
  const flow = nodes(tree, (n) =>
    ["ServiceIntroduction", "Tabs", "ReviewSection"].includes(n.type),
  );
  assert.deepEqual(
    flow.map((n) => n.type),
    ["ServiceIntroduction", "Tabs", "ReviewSection"],
  );
  tabs.props.onChange("comments");
  const comments = h.render(ServiceDetailScreen, { id: service.id });
  assert.equal(
    nodes(comments, (n) => n.type === "ServiceIntroduction").length,
    1,
  );
  assert.equal(nodes(comments, (n) => n.type === "CommentSection").length, 1);
  assert.equal(nodes(comments, (n) => n.type === "ReviewSection").length, 0);
});

test("날짜는 한국 시간 기준이다", () => {
  assert.equal(ymd("2026-11-09T16:30:00Z"), "2026-11-10");
  assert.equal(ymd("2026-11-09T14:59:59Z"), "2026-11-09");
});

test("개인 등록은 team이 null이고 이미지가 없으면 용도별 대표 그림을 쓴다", () => {
  const s = mapService(backend());
  assert.equal(s.team, null);
  assert.equal(s.hasIcon, false);
  assert.equal(s.hasThumb, false);
  assert.equal(s.previews, null);
  assert.equal(s.thumb.kind, "default");
});

test("이미지가 있으면 주소와 미리보기 설정을 옮긴다", () => {
  const s = mapService(
    backend({
      iconUrl: "https://img.example.test/i.png",
      thumbnailUrl: "https://img.example.test/t.png",
      previewImages: [
        "https://img.example.test/p1.png",
        "https://img.example.test/p2.png",
      ],
    }),
  );
  assert.equal(s.hasIcon, true);
  assert.equal(s.hasThumb, true);
  assert.equal(s.iconImg, "https://img.example.test/i.png");
  assert.deepEqual(s.previews, {
    ratio: "port",
    fit: "contain",
    count: 2,
    imgs: [
      "https://img.example.test/p1.png",
      "https://img.example.test/p2.png",
    ],
  });
});

test("알 수 없는 카테고리 코드는 건너뛰고 설명이 없으면 빈 문자열이다", () => {
  const s = mapService(
    backend({ categories: ["UNKNOWN", "PLAY"], description: null }),
  );
  assert.deepEqual(s.cats, ["play"]);
  assert.equal(s.desc, "");
});

test("제작자는 공개 항목만 담는다", () => {
  const u = makerToUser(backend().owner);
  assert.deepEqual(u, {
    id: "u-1",
    nick: "제작자",
    handle: "maker_one",
    color: "#E3E8F0",
    bio: "",
    links: [],
  });
});

test("개인 서비스만 소유자를 제작자 회원 정보로 바꾸고 팀 서비스는 비운다", () => {
  assert.deepEqual(
    makersOf(backend()).map((u) => [u.id, u.handle, u.nick]),
    [["u-1", "maker_one", "제작자"]],
  );
  assert.deepEqual(makersOf(backend({ owner: null, team: teamRef })), []);
});

test("서비스 응답의 팀과 권한(viewer)을 그대로 옮긴다", () => {
  const s = mapService(
    backend({
      owner: null,
      team: teamRef,
      viewer: { canManage: true, canDelete: false },
    }),
  );
  assert.equal(s.owner, "");
  assert.deepEqual({ ...s.team }, teamRef);
  assert.deepEqual({ ...s.viewer }, { canManage: true, canDelete: false });
});
