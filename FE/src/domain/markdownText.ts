// 기호 처리에서 지켜 둘 글자를 잠시 바꿔 둘 문자(유니코드 사용자 정의 영역)
const ESCAPE = 0xe000; // 이스케이프된 기호(\* 등). 기호 글자 코드를 더한다
const CODE = 0xe100; // 인라인 코드. 줄 안의 순번을 더한다
const escaped = /[-]/g;
const code = /[-]/g;

function stripLine(line: string): string {
  // 인라인 코드 안의 글자는 서식으로 보지 않고 그대로 둔다
  const codes: string[] = [];
  const text = line
    .replace(/`([^`]+)`/g, (_, inner: string) => {
      codes.push(inner);
      return String.fromCharCode(CODE + codes.length - 1);
    })
    .replace(/\\([!-/:-@[-`{-~])/g, (_, ch: string) =>
      String.fromCharCode(ESCAPE + ch.charCodeAt(0)),
    )
    .replace(/\\\s*$/, "") // 줄 끝 줄바꿈 표시
    .replace(/^\s*(?:>\s?)+/, "") // 인용
    .replace(/^\s{0,3}#{1,6}\s+/, "") // 제목
    .replace(/^\s*(?:[-*+]|\d+[.)])\s+(?:\[[ xX]\]\s+)?/, "") // 목록·체크리스트
    .replace(/^\s*(?:[-*_]\s*){3,}$/, "") // 가로줄
    .replace(/^\s*\|?(?:\s*:?-+:?\s*\|)*\s*:?-+:?\s*\|?\s*$/, "") // 표 구분 줄
    .replace(/^\s*\|(.*?)\|?\s*$/, "$1") // 표 양 끝 |
    .replace(/\s*\|\s*/g, " ") // 표 칸 사이 |
    // 이미지·링크는 보이는 글자만 남긴다
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/<((?:https?:|mailto:)[^>\s]+)>/g, "$1")
    .replace(/<\/?[a-zA-Z][^>]*>/g, "") // HTML 태그
    .replace(/(\*\*|__)(?=\S)(.+?)(?<=\S)\1/g, "$2")
    .replace(/~~(?=\S)(.+?)(?<=\S)~~/g, "$1")
    .replace(/\*(?=\S)(.+?)(?<=\S)\*/g, "$1")
    .replace(/(?<![\p{L}\p{N}])_(?=\S)(.+?)(?<=\S)_(?![\p{L}\p{N}])/gu, "$1")
    .replace(/\*\*|~~|`/g, "") // 160자에서 잘려 짝이 없는 기호
    .trim();
  return text
    .replace(escaped, (ch) => String.fromCharCode(ch.charCodeAt(0) - ESCAPE))
    .replace(code, (ch) => codes[ch.charCodeAt(0) - CODE] ?? "");
}

/**
 * 마크다운을 목록 미리보기용 글자로 바꾼다. 서식 기호를 빼고 빈 줄은 없앤다.
 * 코드 블록·인라인 코드 안의 글자는 그대로 보여 준다.
 * 일지 목록 카드처럼 본문 앞부분을 짧게 보여 줄 때 쓴다.
 */
export function markdownPlainText(markdown: string): string {
  const lines: string[] = [];
  let fence = ""; // 열려 있는 코드 블록 울타리 글자(` 또는 ~)
  for (const line of markdown.split("\n")) {
    const marker = /^\s*(`{3,}|~{3,})/.exec(line)?.[1][0];
    if (marker && (!fence || marker === fence)) {
      fence = fence ? "" : marker;
      continue;
    }
    lines.push(fence ? line.trim() : stripLine(line));
  }
  return lines.filter(Boolean).join("\n");
}
