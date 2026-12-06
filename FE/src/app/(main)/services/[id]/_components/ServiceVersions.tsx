"use client";

import { useState } from "react";
import type { Service } from "@/api/types";
import { Icon } from "@/components/ui/Icon";
import { helpClass } from "@/components/ui/field";
import { fmtDate } from "@/domain/format";
import { cx } from "@/lib/cx";

function versionRow(v: Service["versions"][number]) {
  return (
    <div
      key={v.id}
      className="grid grid-cols-[96px_1fr_auto] gap-4 border-t border-light py-3 text-13 text-text-2 @max-[560px]/app:grid-cols-1 @max-[560px]/app:gap-1"
    >
      <span className="font-mono">
        {v.ver}
        <br />
        <span className="text-11 text-muted">{fmtDate(v.date)}</span>
      </span>
      <span>
        <b className="block text-14 text-ink">{v.title}</b>
        {v.body}
      </span>
      <span />
    </div>
  );
}

/**
 * 상세 하단의 새로운 소식. 가장 최근 버전 기록 1개는 본문까지 처음부터 보여 주고,
 * 이전 기록은 눌러서 부드럽게 펼치고 접는다.
 */
export function ServiceVersions({ s }: { s: Service }) {
  const [open, setOpen] = useState(false);
  const [latest, ...older] = s.versions;
  return (
    <section className="mt-12 border-t border-border" data-component="versions">
      <h2 className="m-0 flex items-center gap-2 py-4 text-14 font-bold">
        <Icon name="history" size={16} />
        새로운 소식
      </h2>
      {latest ? (
        versionRow(latest)
      ) : (
        <p className={`${helpClass} pb-4`}>아직 버전 기록이 없어요.</p>
      )}
      {older.length > 0 && (
        <>
          <div
            id="version-list"
            className={cx(
              "grid transition-[grid-template-rows,opacity] duration-300 ease-[cubic-bezier(0.2,0.8,0.2,1)]",
              open
                ? "grid-rows-[1fr] opacity-100"
                : "grid-rows-[0fr] opacity-0",
            )}
            inert={!open}
          >
            <div className="min-h-0 overflow-hidden">
              {older.map(versionRow)}
            </div>
          </div>
          <button
            type="button"
            className="flex w-full cursor-pointer items-center gap-2 border-t border-light py-3 text-left text-13 font-semibold text-muted hover:text-ink"
            aria-expanded={open}
            aria-controls="version-list"
            onClick={() => setOpen((o) => !o)}
          >
            {open ? "이전 기록 접기" : `이전 기록 ${older.length}개 보기`}
            <Icon
              name="chevDown"
              size={16}
              className={cx(
                "transition-transform duration-300 ease-[cubic-bezier(0.2,0.8,0.2,1)]",
                open && "rotate-180",
              )}
            />
          </button>
        </>
      )}
    </section>
  );
}
