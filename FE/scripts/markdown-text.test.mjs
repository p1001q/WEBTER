// domain/markdownText.ts 의 목록 미리보기 글자 변환을 확인한다. `pnpm test` 로 실행한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { markdownPlainText } from "../src/domain/markdownText.ts";

test("제목·목록·체크리스트·인용 기호를 빼고 빈 줄을 없앤다", () => {
  assert.equal(
    markdownPlainText(
      "## 이번 주 회고\n\n- 배운 점\n  * 하위 항목\n1. 첫째\n- [x] 끝낸 일\n\n> 인용문",
    ),
    "이번 주 회고\n배운 점\n하위 항목\n첫째\n끝낸 일\n인용문",
  );
});

test("강조·취소선·인라인 코드·링크·이미지는 글자만 남긴다", () => {
  assert.equal(
    markdownPlainText(
      "**굵게**, *기울임*, _밑줄_, ~~취소~~, `코드` [링크](https://a.b) ![그림](https://a.b/c.png) <https://auto.link>",
    ),
    "굵게, 기울임, 밑줄, 취소, 코드 링크 그림 https://auto.link",
  );
});

test("가로줄·코드 블록 울타리·표 구분 줄을 빼고 표 칸은 띄어 쓴다", () => {
  assert.equal(
    markdownPlainText(
      "---\n***\n```js\nconst a = 1;\n```\n| 이름 | 값 |\n| -- | - |\n| A  | 1 |",
    ),
    "const a = 1;\n이름 값\nA 1",
  );
});

test("이스케이프한 기호와 낱말 속 _ 는 글자로 남기고 줄 끝 \\ 는 뺀다", () => {
  assert.equal(
    markdownPlainText("2\\*3=6, 100_000, \\# 샵, 줄 끝\\"),
    "2*3=6, 100_000, # 샵, 줄 끝",
  );
});

test("HTML 태그는 빼고, 잘려서 짝이 없는 강조 기호도 뺀다", () => {
  assert.equal(
    markdownPlainText("<b>html</b> 그리고 **잘린 굵"),
    "html 그리고 잘린 굵",
  );
});

test("코드 블록·인라인 코드 안의 글자는 서식으로 보지 않고 그대로 둔다", () => {
  assert.equal(
    markdownPlainText(
      "```js\nconst mask = a | b;\n# 주석 아님\n```\n`**literal**` 와 `a | b` 그리고 **굵게**",
    ),
    "const mask = a | b;\n# 주석 아님\n**literal** 와 a | b 그리고 굵게",
  );
});
