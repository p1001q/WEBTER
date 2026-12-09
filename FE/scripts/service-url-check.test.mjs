import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

test("주소 검사는 서버 제한보다 길게 기다리고 오류 종류와 안내를 유지한다", async () => {
  const calls = [];
  let response;
  const h = harness({
    "../auth/http": {
      postJson: async (...args) => {
        calls.push(args);
        return response;
      },
    },
  });
  const { withRealServices } = h.load("api/real/serviceActions.ts");
  const api = withRealServices({});
  for (const [state, expected] of [
    ["OK", "ok"],
    ["FORMAT", "format"],
    ["DUPLICATE", "dup"],
    ["UNREACHABLE", "unreachable"],
  ]) {
    response = { state, message: "구체적인 실패 안내" };
    assert.deepEqual(
      await api.checkServiceUrl("https://xn--z69a950boud0sah0a.kr/"),
      { state: expected, msg: response.message },
    );
    assert.equal(calls.at(-1)[0], "/api/services/url-check");
    assert.equal(calls.at(-1)[2], 25_000);
  }
});
