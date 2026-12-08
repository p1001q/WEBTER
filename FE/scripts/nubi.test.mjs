import assert from "node:assert/strict";
import { readFileSync, statSync } from "node:fs";
import { test } from "node:test";
import { NextRequest } from "next/server.js";
import { harness, nodes, text, button } from "./helpers/uiHarness.mjs";

const h = harness({ "@/providers/context": { useWt: () => ({ go() {} }) } });
const { LoadView } = h.load("components/layout/LoadView.tsx");
const { ApiError } = h.load("api/errors.ts");
const { NUBI_ASSETS } = h.load("lib/nubiAssets.ts");
const mascots = (tree) => nodes(tree, (n) => n.type === "Nubi");

test("로딩 스켈레톤과 정상 데이터에는 누비를 추가하지 않는다", () => {
  const props = { retry() {}, children: (data) => data };
  const loading = h.render(LoadView, {
    ...props,
    state: { status: "loading" },
  });
  assert.equal(
    nodes(loading, (n) => n.props?.["aria-busy"])[0].props["aria-busy"],
    "true",
  );
  assert.equal(mascots(loading).length, 0);
  assert.equal(nodes(loading, (n) => n.type === "Skeleton").length, 3);
  assert.equal(
    text(
      h.render(LoadView, {
        ...props,
        state: { status: "ready", data: "기존 결과" },
      }),
    ),
    "기존 결과",
  );
});

test("404와 접근 제한을 구분하고 서버·네트워크 오류의 재시도를 보존한다", () => {
  let retries = 0;
  const props = { retry: () => retries++, children() {} };
  for (const [kind, variant] of [
    ["notFound", "notFound"],
    ["forbidden", "restricted"],
  ]) {
    const tree = h.render(LoadView, {
      ...props,
      state: { status: "error", error: new ApiError(kind) },
    });
    assert.equal(tree.type.name, "Restricted");
    assert.equal(tree.props.variant, variant);
  }
  for (const kind of ["server", "network"]) {
    const error = new ApiError(kind);
    const tree = h.render(LoadView, {
      ...props,
      state: { status: "error", error },
    });
    assert.equal(mascots(tree)[0].props.variant, "error");
    assert.ok(text(tree).includes(error.message));
    button(tree, "다시 시도").props.onClick();
  }
  assert.equal(retries, 2);
});

test("검색 빈 화면은 수영 누비, 일반 빈 목록은 누워 있는 누비, 끄면 아이콘을 쓴다", () => {
  const { EmptyState } = harness({
    "./Nubi": { Nubi: "Nubi" },
    "./Icon": { Icon: "Icon" },
    "./Button": { Button: "Button" },
  }).load("components/ui/EmptyState.tsx");
  const props = {
    title: "검색 결과가 없어요",
    desc: "다른 단어로 검색해 보세요.",
  };
  const empty = EmptyState({ ...props, nubi: true });
  assert.equal(mascots(empty)[0].props.variant, "empty");
  assert.ok(text(empty).includes(props.desc));
  assert.equal(mascots(EmptyState(props))[0].props.variant, "flop");
  assert.equal(mascots(EmptyState({ ...props, nubi: false })).length, 0);
});

test("앱 및 루트 오류는 provider 없이 당황 누비와 복구 버튼을 표시한다", () => {
  for (const file of ["app/error.tsx", "app/global-error.tsx"]) {
    let retries = 0;
    const Component = harness().load(file).default;
    const tree = Component({
      error: new Error("test"),
      reset: () => retries++,
    });
    assert.equal(mascots(tree)[0].props.variant, "error");
    nodes(
      tree,
      (n) => n.type === "button" || n.type === "Button",
    )[0].props.onClick();
    assert.equal(retries, 1);
  }
});

test("모션 줄이기 설정에는 정지 WebP를 선택하고 장식 이미지는 접근성 트리에서 제외한다", () => {
  const { Nubi } = h.load("components/ui/Nubi.tsx");
  let total = 0;
  for (const variant of Object.keys(NUBI_ASSETS)) {
    const tree = Nubi({ variant });
    const source = nodes(tree, (n) => n.type === "source")[0];
    const image = nodes(tree, (n) => n.type === "img")[0];
    assert.equal(source.props.media, "(prefers-reduced-motion: reduce)");
    assert.equal(image.props.alt, "");
    assert.equal(image.props["aria-hidden"], "true");
    assert.equal(image.props.width, image.props.height);
    for (const [path, animated] of [
      [source.props.srcSet, false],
      [image.props.src, true],
    ]) {
      const file = new URL(`../public${path}`, import.meta.url);
      const data = readFileSync(file);
      assert.equal(data.toString("ascii", 8, 12), "WEBP");
      const chunks = [];
      for (let offset = 12; offset + 8 <= data.length;) {
        chunks.push(data.toString("ascii", offset, offset + 4));
        const size = data.readUInt32LE(offset + 4);
        offset += 8 + size + (size % 2);
      }
      assert.equal(chunks.includes("ANIM"), animated);
      if (animated) total += statSync(file).size;
    }
  }
  assert.ok(total < 3_400_000, `움짤 6종 전체 ${total} bytes`);
});

const { shouldShowMaintenance } = h.load("lib/maintenance.ts");
test("점검은 명시한 true에만 켜지고 이미지·CSS·Next 자산·API를 차단하지 않는다", () => {
  for (const flag of [undefined, "false", "", "TRUE", "1"])
    assert.equal(shouldShowMaintenance(flag, "/search"), false);
  for (const path of ["/", "/search", "/services/1", "/does-not-exist"])
    assert.equal(shouldShowMaintenance("true", path), true);
  for (const path of [
    "/_next/static/a.js",
    "/nubi/a.webp",
    "/brand/logo.png",
    "/status/status.css",
    "/status/maintenance.html",
    "/500.html",
    "/api/auth/callback",
    "/robots.txt",
  ])
    assert.equal(shouldShowMaintenance("true", path), false);
});

test("점검 proxy는 503·재시도·색인/캐시 금지 및 기존 보안 헤더를 함께 돌려준다", async (t) => {
  const old = process.env.WEBTER_MAINTENANCE_MODE;
  t.after(() => {
    if (old === undefined) delete process.env.WEBTER_MAINTENANCE_MODE;
    else process.env.WEBTER_MAINTENANCE_MODE = old;
  });
  const { proxy } = h.load("proxy.ts");
  process.env.WEBTER_MAINTENANCE_MODE = "true";
  const response = proxy(
    new NextRequest("https://app.webter.store/search?q=test"),
  );
  assert.equal(response.status, 503);
  assert.equal(response.headers.get("x-middleware-rewrite"), null);
  assert.match(await response.text(), /웹터를 점검하고 있어요/);
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  assert.equal(response.headers.get("Retry-After"), "300");
  assert.match(response.headers.get("X-Robots-Tag"), /noindex/);
  assert.match(response.headers.get("Content-Security-Policy"), /nonce-/);
  assert.equal(response.headers.get("X-Content-Type-Options"), "nosniff");
  assert.equal(
    proxy(new NextRequest("https://app.webter.store/nubi/a.webp")).status,
    200,
  );
  process.env.WEBTER_MAINTENANCE_MODE = "false";
  const normal = proxy(new NextRequest("https://app.webter.store/search"));
  assert.equal(normal.headers.get("x-middleware-rewrite"), null);
  assert.equal(normal.status, 200);
});

test("정적 점검·장애 안내는 앱 스크립트 없이 자체 자산과 복귀 링크로 동작한다", () => {
  for (const [file, variant] of [
    ["status/maintenance.html", "maintenance"],
    ["500.html", "error"],
  ]) {
    const html =
      variant === "maintenance"
        ? h.load("lib/maintenanceDocument.ts").MAINTENANCE_HTML
        : readFileSync(new URL(`../public/${file}`, import.meta.url), "utf8");
    assert.doesNotMatch(html, /<script|https?:\/\//);
    assert.ok(html.includes(NUBI_ASSETS[variant].motion));
    assert.ok(html.includes(NUBI_ASSETS[variant].still));
    assert.match(html, /prefers-reduced-motion/);
    assert.match(html, /noindex, nofollow/);
    assert.match(html, /href="\/"/);
  }
});
