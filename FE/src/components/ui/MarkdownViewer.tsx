"use client";

import dynamic from "next/dynamic";

// 작성 화면과 같은 편집기를 브라우저에서만 불러온다
const CrepeMarkdown = dynamic(() => import("./CrepeMarkdown"), {
  ssr: false,
  loading: () => <p className="text-14 text-muted">내용을 불러오는 중…</p>,
});

/** 개발 회고 읽기 화면: 작성할 때와 같은 편집기를 읽기 전용으로 띄워 쓰는 화면과 똑같이 보여 준다 */
export function MarkdownViewer({ children }: { children: string }) {
  return (
    <div className="min-w-0">
      <CrepeMarkdown key={children} value={children} view />
    </div>
  );
}
