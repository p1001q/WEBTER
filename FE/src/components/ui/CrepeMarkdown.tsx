"use client";

import { useEffect, useRef } from "react";
import { Crepe } from "@milkdown/crepe";
import { remarkStringifyOptionsCtx } from "@milkdown/kit/core";
import { uploadConfig } from "@milkdown/kit/plugin/upload";
// 쓰는 기능의 테마만 불러온다(코드 블록 CodeMirror·이미지 업로드·수식·AI는 끈다)
import "@milkdown/crepe/theme/common/prosemirror.css";
import "@milkdown/crepe/theme/common/reset.css";
import "@milkdown/crepe/theme/common/block-edit.css";
import "@milkdown/crepe/theme/common/cursor.css";
import "@milkdown/crepe/theme/common/link-tooltip.css";
import "@milkdown/crepe/theme/common/list-item.css";
import "@milkdown/crepe/theme/common/placeholder.css";
import "@milkdown/crepe/theme/common/toolbar.css";
import "@milkdown/crepe/theme/common/table.css";
import "@milkdown/crepe/theme/frame.css";
import "./crepeMarkdown.css";

/** 링크는 http(s)만 새 탭으로 연다. 그 밖의 주소(javascript: 등)는 열지 않는다 */
function openSafeLink(event: MouseEvent) {
  const anchor = (event.target as HTMLElement | null)?.closest("a");
  if (!anchor) return;
  event.preventDefault();
  const href = anchor.getAttribute("href") ?? "";
  if (/^https?:\/\//i.test(href))
    window.open(href, "_blank", "noopener,noreferrer");
}

/**
 * 마크다운을 서식이 보이는 상태로 쓰고 읽는다(Milkdown Crepe).
 * 회고 작성과 회고 보기가 같은 편집기로 그려 두 화면이 똑같이 보이게 한다. 저장 형식은 마크다운이다.
 * value는 처음 만들 때만 읽는다. 다른 글을 보여 주려면 key를 바꿔 새로 만든다.
 */
export default function CrepeMarkdown({
  value,
  onChange,
  readOnly = false,
  view = false,
  placeholder = "",
  labelledBy,
}: {
  value: string;
  onChange?: (markdown: string) => void;
  /** 잠시 편집을 막는다(저장 중 등) */
  readOnly?: boolean;
  /** 읽기 화면: 편집 없이 보여 주고 편집용 여백·도구를 뺀다 */
  view?: boolean;
  placeholder?: string;
  labelledBy?: string;
}) {
  const root = useRef<HTMLDivElement>(null);
  const crepeRef = useRef<Crepe | null>(null);
  const change = useRef(onChange);
  const locked = useRef(view || readOnly);
  const initial = useRef({ value, placeholder, labelledBy, view });

  useEffect(() => {
    change.current = onChange;
  }, [onChange]);

  useEffect(() => {
    const el = root.current;
    if (!el) return;
    const opts = initial.current;
    // 실행마다 새 자리에 만든다. 개발 모드에서 effect가 두 번 돌 때 이전 편집기와 섞이지 않게 한다
    const host = document.createElement("div");
    el.appendChild(host);
    const crepe = new Crepe({
      root: host,
      defaultValue: opts.value,
      features: {
        [Crepe.Feature.CodeMirror]: false,
        [Crepe.Feature.ImageBlock]: false,
        [Crepe.Feature.Latex]: false,
        [Crepe.Feature.AI]: false,
        [Crepe.Feature.TopBar]: false,
      },
      featureConfigs: {
        [Crepe.Feature.Placeholder]: { text: opts.placeholder, mode: "doc" },
      },
    });
    // 저장할 때 목록·가로줄 기호를 흔히 쓰는 - 로 적는다(기본값 * 를 쓰면 기존 글의 표기가 바뀐다)
    crepe.editor.config((ctx) => {
      ctx.update(remarkStringifyOptionsCtx, (prev) => ({
        ...prev,
        bullet: "-" as const,
        rule: "-" as const,
      }));
      // 이미지 업로드를 쓰지 않으므로 파일 붙여넣기·끌어 놓기로 이미지를 넣지 않는다
      // (기본 동작은 다시 열면 사라지는 blob: 주소를 본문에 저장한다)
      ctx.update(uploadConfig.key, (prev) => ({
        ...prev,
        uploader: async () => [],
      }));
    });
    crepe.on((api) =>
      api.markdownUpdated((_ctx, markdown) => change.current?.(markdown)),
    );
    let alive = true;
    const created = crepe.create().then(() => {
      if (!alive) return;
      crepe.setReadonly(locked.current);
      const content = host.querySelector(".ProseMirror");
      // 읽기 화면은 입력칸이 아니므로 입력칸 역할을 뺀다
      if (content && opts.view) content.removeAttribute("role");
      if (content && !opts.view) {
        content.setAttribute("role", "textbox");
        content.setAttribute("aria-multiline", "true");
        if (opts.labelledBy)
          content.setAttribute("aria-labelledby", opts.labelledBy);
      }
      crepeRef.current = crepe;
    });
    if (opts.view) el.addEventListener("click", openSafeLink);
    return () => {
      alive = false;
      crepeRef.current = null;
      el.removeEventListener("click", openSafeLink);
      void created.then(() => {
        void crepe.destroy();
        host.remove();
      });
    };
  }, []);

  useEffect(() => {
    locked.current = view || readOnly;
    crepeRef.current?.setReadonly(locked.current);
  }, [readOnly, view]);

  return (
    <div
      ref={root}
      className={view ? "wt-crepe wt-crepe-view" : "wt-crepe wt-crepe-edit"}
    />
  );
}
