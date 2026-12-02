// 취소 신호와 시간 제한을 묶는 withTimeout 이 AbortSignal.any 없이도 동작하는지 확인한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const { withTimeout } = harness().load("api/auth/http.ts");

test("취소 신호가 없으면 시간 제한만 쓴다", () => {
  const g = withTimeout(undefined);
  assert.equal(g.signal.aborted, false);
  g.release();
});

test("AbortSignal.any 가 없으면 AbortController 로 두 신호를 잇는다", () => {
  const any = AbortSignal.any;
  // @ts-expect-error 지원하지 않는 브라우저를 흉내 낸다
  delete AbortSignal.any;
  try {
    const cancel = new AbortController();
    const g = withTimeout(cancel.signal);
    assert.equal(g.signal.aborted, false);
    cancel.abort();
    assert.equal(g.signal.aborted, true);
    g.release();

    // 이미 취소된 신호는 바로 취소 상태다
    const done = new AbortController();
    done.abort();
    assert.equal(withTimeout(done.signal).signal.aborted, true);

    // 시간이 지나면 취소된다
    const slow = withTimeout(new AbortController().signal, 5);
    assert.equal(slow.signal.aborted, false);
    return new Promise((resolve) =>
      setTimeout(() => {
        assert.equal(slow.signal.aborted, true);
        resolve();
      }, 40),
    );
  } finally {
    AbortSignal.any = any;
  }
});

test("요청이 끝나 release 하면 취소해도 이어진 신호는 바뀌지 않는다", () => {
  const any = AbortSignal.any;
  // @ts-expect-error 지원하지 않는 브라우저를 흉내 낸다
  delete AbortSignal.any;
  try {
    const cancel = new AbortController();
    const g = withTimeout(cancel.signal);
    g.release();
    cancel.abort();
    assert.equal(g.signal.aborted, false);
  } finally {
    AbortSignal.any = any;
  }
});
