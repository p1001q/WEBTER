// 이스케이프된 기호(\* 등)를 잠시 바꿔 둘 문자 범위. 기호 처리 뒤 원래 글자로 되돌린다
const HOLD = 0xe000;
const held = /[-]/g;

function stripLine(line: string): string {
  return (
    line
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
      .replace(/`([^`]+)`/g, "$1")
      .replace(/(\*\*|__)(?=\S)(.+?)(?<=\S)\1/g, "$2")
      .replace(/~~(?=\S)(.+?)(?<=\S)~~/g, "$1")
      .replace(/\*(?=\S)(.+?)(?<=\S)\*/g, "$1")
      .replace(/(?<![\p{L}\p{N}])_(?=\S)(.+?)(?<=\S)_(?![\p{L}\p{N}])/gu, "$1")
      // 160자에서 잘려 짝이 없는 기호
      .replace(/\*\*|~~|`/g, "")
      .trim()
  );
}

/**
 * 마크다운을 목록 미리보기용 글자로 바꾼다. 서식 기호를 빼고 빈 줄은 없앤다.
 * 회고 목록 카드처럼 본문 앞부분을 짧게 보여 줄 때 쓴다.
 */
export function markdownPlainText(markdown: string): string {
  return markdown
    .replace(/\\([!-/:-@[-`{-~])/g, (_, ch: string) =>
      String.fromCharCode(HOLD + ch.charCodeAt(0)),
    )
    .split("\n")
    .filter((line) => !/^\s*(?:```|~~~)/.test(line)) // 코드 블록 울타리
    .map(stripLine)
    .filter(Boolean)
    .join("\n")
    .replace(held, (ch) => String.fromCharCode(ch.charCodeAt(0) - HOLD));
}
