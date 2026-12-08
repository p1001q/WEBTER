"use client";

import { useEffect, useRef } from "react";
import type { ReactNode } from "react";
import type { Service } from "@/api/types";
import { Icon } from "@/components/ui/Icon";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";
import { stickyAsideClass } from "../../_components/formStyles";
import { CardDetailPreview } from "./DetailPreviewButton";
import { FloatAside } from "./FloatAside";

/** 서비스 폼 오른쪽: 카드 미리보기와 필수 항목 진행 */
export function FormAside({
  preview,
  required,
  onJump,
  draftSave,
  draftError,
}: {
  preview: Service;
  /** [항목 이름, 채웠는지] */
  required: [string, boolean, string][];
  /** 항목을 누르면 해당 입력으로 이동한다 */
  onJump: (field: string) => void;
  draftSave?: ReactNode;
  draftError?: string;
}) {
  const done = required.filter((r) => r[1]).length;
  const box = useRef<HTMLDivElement>(null);
  const prevDone = useRef(done);
  // 필수 항목을 채우면 잘려 있던 필수 항목 카드가 전부 보이도록 이 영역만 부드럽게 스크롤한다
  useEffect(() => {
    if (done === prevDone.current) return;
    prevDone.current = done;
    const el = box.current;
    const scroller = el?.parentElement;
    if (!el || !scroller || scroller.scrollHeight <= scroller.clientHeight)
      return;
    const bottom = el.offsetTop + el.offsetHeight;
    const top = scroller.scrollTop;
    const visible = scroller.clientHeight;
    if (bottom <= top + visible && el.offsetTop >= top) return;
    scroller.scrollTo({
      top: Math.max(0, bottom - visible + 8),
      behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "auto"
        : "smooth",
    });
  }, [done]);
  return (
    <aside className="self-stretch">
      <FloatAside
        className={cx(
          stickyAsideClass,
          // 스크롤은 되지만 스크롤바는 보이지 않게 한다
          "[scrollbar-width:none]! [&::-webkit-scrollbar]:hidden",
        )}
      >
        <CardDetailPreview preview={preview} footerStart={draftSave} />
        {draftError && (
          <p className="text-12 text-wine" role="alert">
            임시 저장하지 못했어요. {draftError}
          </p>
        )}
        <div
          ref={box}
          className={`${boxClass} flex flex-col gap-2.5 px-[18px] py-4`}
          data-component="required-progress"
        >
          <div className="flex justify-between text-13">
            <b>필수 항목</b>
            <span className="font-mono">
              {done}/{required.length}
            </span>
          </div>
          <div className="h-1.5 overflow-hidden rounded-[3px] bg-light">
            <i
              className="block h-full bg-navy transition-[width] duration-500 ease-[cubic-bezier(0.2,0.8,0.2,1)] motion-reduce:transition-none"
              style={{ width: (done / required.length) * 100 + "%" }}
            />
          </div>
          <ul className="m-0 flex list-none flex-col gap-1.5 p-0 text-13">
            {required.map(([l, ok, field]) => (
              <li key={l}>
                <button
                  type="button"
                  className={cx(
                    "flex w-full items-center gap-2 rounded-sm py-0.5 text-left text-13 transition-colors hover:bg-light focus-visible:outline-2 focus-visible:outline-navy",
                    ok
                      ? "font-semibold text-navy [&_svg]:text-navy"
                      : "text-gold-deep [&_svg]:text-gold",
                  )}
                  onClick={() => onJump(field)}
                >
                  <Icon name={ok ? "check" : "minus"} size={14} stroke={2.2} />
                  {l}
                </button>
              </li>
            ))}
          </ul>
        </div>
      </FloatAside>
    </aside>
  );
}
