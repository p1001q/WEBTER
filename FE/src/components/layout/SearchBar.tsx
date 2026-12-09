"use client";

import { useEffect, useId, useRef, useState, type FormEvent } from "react";
import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { Icon } from "@/components/ui/Icon";
import { cx } from "@/lib/cx";
import { useWtUi } from "@/providers/context";
import { useRecentKeywords } from "./useRecentKeywords";

export function SearchBar({
  initial = "",
  size,
  autoFocus,
  onActivate,
  onBlurEmpty,
  onEscape,
  onQueryChange,
}: {
  initial?: string;
  size?: "sm";
  autoFocus?: boolean;
  onActivate?: () => void;
  /** 입력이 비어 있는 채로 검색창을 벗어났을 때 */
  onBlurEmpty?: () => void;
  /** Esc 를 눌렀을 때 */
  onEscape?: () => void;
  /** 입력이 바뀔 때마다 현재 검색어를 알린다 */
  onQueryChange?: (q: string) => void;
}) {
  const wt = useWtUi();
  const recent = useRecentKeywords();
  const [q, setQ] = useState(initial);
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  // 주소의 검색어가 바뀌면(뒤로 가기 등) 입력칸도 따라간다
  const [prevInitial, setPrevInitial] = useState(initial);
  if (prevInitial !== initial) {
    setPrevInitial(initial);
    setQ(initial);
  }
  // 검색을 실행하면 오른쪽 검색 버튼이 딸깍 눌렸다 올라온다
  const [clicked, setClicked] = useState(false);
  useEffect(() => {
    if (!clicked) return;
    const t = setTimeout(() => setClicked(false), 170);
    return () => clearTimeout(t);
  }, [clicked]);
  const submit = (e: FormEvent) => {
    e.preventDefault();
    const word = q.trim();
    if (!word) return;
    setClicked(true);
    trackAnalyticsEvent("search_submitted", { list_type: "search" });
    recent.add(word);
    wt.go("search", { q: word });
  };
  const sm = size === "sm";
  return (
    <form
      className={cx(
        // 아래쪽 두꺼운 테두리가 있는 블록 모양. 포커스를 받아도 색이 바뀌거나 빛나지 않는다
        "flex min-w-0 items-center gap-3 overflow-hidden rounded-pill bg-white pl-5 shadow-[inset_0_1px_0_#fff,0_0_0_1px_#e8e2d4,0_5px_0_#f1ece0] @max-[560px]/app:pl-[18px]",
        sm ? "h-[50px]" : "h-[60px] @max-[560px]/app:h-[52px]",
      )}
      onSubmit={submit}
      role="search"
      onClick={(event) => {
        if (!(event.target as Element).closest("button"))
          input.current?.focus();
      }}
    >
      <span aria-hidden="true" className="w-5 shrink-0" />
      <label htmlFor={id} className="sr-only">
        서비스·회원 검색
      </label>
      <input
        id={id}
        ref={input}
        value={q}
        onChange={(e) => {
          setQ(e.target.value);
          onQueryChange?.(e.target.value);
        }}
        autoComplete="off"
        placeholder="서비스, 회원 아이디·닉네임 검색"
        autoFocus={autoFocus}
        onFocus={onActivate}
        onBlur={() => {
          if (!q.trim()) onBlurEmpty?.();
        }}
        onKeyDown={(e) => {
          // 한글 조합을 확정하는 Enter 가 검색까지 두 번 처리되지 않게 한다
          if (e.key === "Enter" && e.nativeEvent.isComposing)
            e.preventDefault();
          if (e.key === "Escape") {
            e.currentTarget.blur();
            onEscape?.();
          }
        }}
        className={cx(
          "min-w-0 flex-1 bg-transparent px-0.5 py-px text-ink outline-none placeholder:text-placeholder",
          sm
            ? "text-15 @max-[560px]/app:text-16"
            : "text-[17px] @max-[560px]/app:text-16",
        )}
      />
      {q && (
        <button
          type="button"
          className="grid size-8 shrink-0 place-items-center rounded-full text-muted hover:bg-light hover:text-ink"
          aria-label="검색어 지우기"
          // 포커스가 먼저 빠져 검색 화면이 닫히지 않게 한다
          onMouseDown={(e) => e.preventDefault()}
          onClick={() => {
            setQ("");
            onQueryChange?.("");
            input.current?.blur();
          }}
        >
          <Icon name="close" size={16} stroke={2} />
        </button>
      )}
      <button
        className={cx(
          "group/go relative grid h-full w-[58px] shrink-0 place-items-center border-0 border-l-2 border-l-[#f1ece0] bg-transparent text-[#8f8878] transition-[background-color,box-shadow,color] duration-100 hover:text-navy focus-visible:text-navy",
          clicked &&
            "bg-[#f6f2e7]! text-navy shadow-[inset_0_3px_5px_rgb(90_80_55/0.22)]",
        )}
        type="submit"
        aria-label="검색"
        onMouseDown={(e) => e.preventDefault()}
        onClick={() => setClicked(true)}
      >
        <Icon
          name="search"
          size={20}
          stroke={2}
          className={cx(
            "transition-transform duration-100",
            clicked && "translate-y-0.5 scale-90",
          )}
        />
      </button>
    </form>
  );
}
