// domain/shareLink.ts 의 공유 링크 버전 값을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { shareVersion } from "../src/domain/shareLink.ts";

const base = {
  name: "타이머",
  tagline: "집중 시간을 재요",
  thumbImg: "https://cdn.test/t.png",
  iconImg: null,
};

test("같은 미리보기 값이면 같은 버전 값을 준다", () => {
  assert.equal(shareVersion(base), shareVersion({ ...base }));
  assert.match(shareVersion(base), /^[0-9a-z]{1,7}$/);
});

test("이름·소개·썸네일·아이콘 중 하나라도 바뀌면 버전 값이 바뀐다", () => {
  const v = shareVersion(base);
  for (const changed of [
    { name: "타이머2" },
    { tagline: "집중 시간을 잰다" },
    { thumbImg: "https://cdn.test/t2.png" },
    { iconImg: "https://cdn.test/i.png" },
  ])
    assert.notEqual(
      shareVersion({ ...base, ...changed }),
      v,
      JSON.stringify(changed),
    );
});

test("이미지가 없음(null)과 빈 값은 같게 본다", () => {
  assert.equal(
    shareVersion({ ...base, iconImg: null }),
    shareVersion({ ...base, iconImg: undefined }),
  );
});
