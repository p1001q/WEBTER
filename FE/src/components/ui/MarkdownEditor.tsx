"use client";

import dynamic from "next/dynamic";
import { useId, useState } from "react";
import { POLICY } from "@/domain/policy";
import { labelClass } from "./field";
import { SegmentedControl } from "./SegmentedControl";

const MAX = POLICY.reflectionBodyMax;

// 편집기는 브라우저에서만 동작하므로 서버 렌더링에서 빼고, 개발 일지 화면을 열 때만 불러온다
const CrepeMarkdown = dynamic(() => import("./CrepeMarkdown"), {
  ssr: false,
  loading: () => (
    <p className="min-h-[360px] p-5 text-14 text-muted">
      편집기를 불러오는 중…
    </p>
  ),
});

type Mode = "preview" | "markdown";

/**
 * 개발 일지 본문 편집기.
 * `미리보기`는 서식이 입력 즉시 적용된 최종 결과 모양으로 쓰고, `마크다운`은 # 같은 원문 문자를 그대로 보며 쓴다.
 * 두 모드는 같은 마크다운 문자열을 공유하므로 전환해도 내용이 그대로 이어진다.
 */
export function MarkdownEditor({
  value,
  onChange,
  disabled = false,
  resetKey,
  label = "개발 일지 내용",
  max = MAX,
  placeholder = "배운 점과 다음 계획을 적어 보세요. / 를 입력하면 제목·목록·표 등을 고를 수 있어요.",
}: {
  value: string;
  onChange: (value: string) => void;
  disabled?: boolean;
  /** 바뀌면 편집기를 새로 만들어 value 로 다시 채운다(임시저장 불러오기 등) */
  resetKey?: string | number;
  /** 편집기 위의 이름(개발 일지·서비스 상세 설명 등이 같이 쓴다) */
  label?: string;
  /** 최대 글자 수 */
  max?: number;
  placeholder?: string;
}) {
  const id = useId();
  const [mode, setMode] = useState<Mode>("preview");
  // 미리보기 편집기는 처음 값만 읽으므로, 모드를 오갈 때 최신 문자열로 새로 만든다
  const [mounts, setMounts] = useState(0);
  // 편집기가 낸 값이 아닌 값이 밖에서 들어오면(AI 자동 채우기 반영 등) 편집기를 새로 만들어 바로 보이게 한다
  const [emitted, setEmitted] = useState(value);
  const [external, setExternal] = useState(0);
  if (value !== emitted) {
    setEmitted(value);
    setExternal((n) => n + 1);
  }
  const emit = (next: string) => {
    setEmitted(next);
    onChange(next);
  };
  const change = (next: Mode) => {
    setMounts((n) => n + 1);
    setMode(next);
  };
  const over = value.length > max;
  return (
    <div className="min-w-0">
      <div className="mb-2 flex items-center justify-between gap-3">
        <span className={labelClass} id={id}>
          {label}
        </span>
        <SegmentedControl
          label="편집 방식"
          value={mode}
          onChange={change}
          options={[
            ["preview", "미리보기"],
            ["markdown", "마크다운"],
          ]}
        />
      </div>
      <div className="rounded-md border border-border bg-card">
        {mode === "preview" ? (
          <CrepeMarkdown
            key={`${mounts}|${external}|${resetKey ?? ""}`}
            value={value}
            onChange={emit}
            readOnly={disabled}
            labelledBy={id}
            placeholder={placeholder}
          />
        ) : (
          <textarea
            aria-labelledby={id}
            className="block min-h-[360px] w-full resize-y rounded-md bg-transparent p-5 font-mono text-14 leading-[1.7] text-ink outline-none"
            value={value}
            disabled={disabled}
            spellCheck={false}
            onChange={(e) => emit(e.target.value)}
            placeholder={placeholder}
          />
        )}
      </div>
      <div className="mt-2 flex justify-between gap-2 text-12 text-muted">
        <span>
          {mode === "preview"
            ? "## 제목, - 목록, > 인용, ``` 코드 블록처럼 바로 입력해도 돼요"
            : "마크다운 원문이에요. 미리보기로 바꾸면 서식이 적용된 모습을 볼 수 있어요"}
        </span>
        <span className={over ? "font-semibold text-wine" : undefined}>
          {value.length.toLocaleString()} / {max.toLocaleString()}
        </span>
      </div>
      {over && (
        <p role="alert" className="mt-1 text-12 text-wine">
          {max.toLocaleString()}자를 넘으면 저장할 수 없어요.
        </p>
      )}
    </div>
  );
}
