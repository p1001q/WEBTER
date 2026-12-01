"use client";

import dynamic from "next/dynamic";
import { useId } from "react";
import { POLICY } from "@/domain/policy";
import { labelClass } from "./field";

const MAX = POLICY.reflectionBodyMax;

// 편집기는 브라우저에서만 동작하므로 서버 렌더링에서 빼고, 회고 화면을 열 때만 불러온다
const CrepeMarkdown = dynamic(() => import("./CrepeMarkdown"), {
  ssr: false,
  loading: () => (
    <p className="min-h-[360px] p-5 text-14 text-muted">
      편집기를 불러오는 중…
    </p>
  ),
});

/** 회고 본문 편집기: 서식이 보이는 상태로 쓰고 마크다운으로 저장한다 */
export function MarkdownEditor({
  value,
  onChange,
  disabled = false,
}: {
  value: string;
  onChange: (value: string) => void;
  disabled?: boolean;
}) {
  const id = useId();
  const over = value.length > MAX;
  return (
    <div className="min-w-0">
      <div className="mb-2">
        <span className={labelClass} id={id}>
          회고 내용
        </span>
      </div>
      <div className="rounded-md border border-border bg-card">
        <CrepeMarkdown
          value={value}
          onChange={onChange}
          readOnly={disabled}
          labelledBy={id}
          placeholder="배운 점과 다음 계획을 적어 보세요. / 를 입력하면 제목·목록·표 등을 고를 수 있어요."
        />
      </div>
      <div className="mt-2 flex justify-between gap-2 text-12 text-muted">
        <span>
          ## 제목, - 목록, &gt; 인용, ``` 코드 블록처럼 바로 입력해도 돼요
        </span>
        <span className={over ? "font-semibold text-wine" : undefined}>
          {value.length.toLocaleString()} / {MAX.toLocaleString()}
        </span>
      </div>
      {over && (
        <p role="alert" className="mt-1 text-12 text-wine">
          {MAX.toLocaleString()}자를 넘으면 저장할 수 없어요.
        </p>
      )}
    </div>
  );
}
