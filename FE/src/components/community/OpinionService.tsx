"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import type { ServiceCardData } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { fetchSearchPage } from "@/api/real/serviceSearchApi";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";
import { inputClass } from "@/components/ui/field";
import { FILTER_DEFAULT } from "@/domain/filter";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

function Icon36({ s }: { s: ServiceCardData }) {
  return (
    <span className="inline-grid size-9 shrink-0 place-items-center overflow-hidden rounded-md border border-ink/6 bg-light text-14 font-bold">
      {s.iconUrl ? (
        <SafeImg
          src={s.iconUrl}
          className="size-full object-cover"
          fallback={s.name.slice(0, 1)}
        />
      ) : (
        s.name.slice(0, 1)
      )}
    </span>
  );
}

/** 의견에 붙은 서비스. 아이콘·제목·한 줄 소개만 보이고 누르면 서비스 상세로 간다 */
export function OpinionServiceBlock({
  s,
  onRemove,
  className,
}: {
  s: ServiceCardData;
  /** 주면 작성 중인 첨부를 뺄 수 있다(링크 대신 표시만) */
  onRemove?: () => void;
  className?: string;
}) {
  const body = (
    <>
      <Icon36 s={s} />
      <span className="min-w-0 flex-1">
        <b className="block truncate text-13 text-ink">{s.name}</b>
        <span className="block truncate text-12 text-muted">{s.tagline}</span>
      </span>
    </>
  );
  const cls = cx(
    "flex items-center gap-2.5 rounded-md border border-border bg-card px-2.5 py-2",
    className,
  );
  return onRemove ? (
    <div className={cls}>
      {body}
      <button
        type="button"
        aria-label="서비스 첨부 빼기"
        className="grid size-6 place-items-center rounded-full border-0 bg-transparent p-0 text-muted hover:bg-light"
        onClick={onRemove}
      >
        <Icon name="close" size={14} />
      </button>
    </div>
  ) : (
    <RouteLink
      to="detail"
      params={{ id: s.id }}
      className={cx(cls, "hover:border-border-strong")}
    >
      {body}
    </RouteLink>
  );
}

/** 의견에 서비스를 붙이는 선택 입력. 서비스 이름으로 검색해 고른다 */
export function OpinionServicePicker({
  value,
  onChange,
}: {
  value: ServiceCardData | null;
  onChange: (s: ServiceCardData | null) => void;
}) {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState("");
  const [found, setFound] = useState<ServiceCardData[]>([]);
  useEffect(() => {
    const key = q.trim();
    if (!open || !key || !realAuth) return;
    let live = true;
    const t = setTimeout(async () => {
      try {
        const page = await fetchSearchPage(
          {
            q: key,
            filter: { ...FILTER_DEFAULT, use: ["live", "stop"] },
            mobileOnly: false,
            sort: "rel",
          },
          0,
        );
        if (live)
          setFound(
            page.direct.slice(0, 6).map((s) => ({
              id: s.id,
              name: s.name,
              tagline: s.tagline,
              iconUrl: s.iconImg ?? null,
            })),
          );
      } catch (e) {
        if (live) wt.toast(failureText("검색하지", toApiError(e)));
      }
    }, 300);
    return () => {
      live = false;
      clearTimeout(t);
    };
    // wt 는 매 렌더 새로 만들어진다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q, open]);
  if (value)
    return <OpinionServiceBlock s={value} onRemove={() => onChange(null)} />;
  if (!open)
    return (
      <button
        type="button"
        className="inline-flex w-fit items-center gap-1.5 rounded-md border border-dashed border-border-strong bg-transparent px-3 py-2 text-13 text-text-2 hover:bg-light"
        onClick={() => setOpen(true)}
      >
        <Icon name="link" size={14} />
        서비스 첨부 <span className="text-muted">선택</span>
      </button>
    );
  return (
    <div className="grid gap-2">
      <input
        className={inputClass}
        value={q}
        placeholder="서비스 이름으로 찾기"
        aria-label="첨부할 서비스 검색"
        onChange={(e) => setQ(e.target.value)}
      />
      {q.trim() && found.length > 0 && (
        <ul className="m-0 grid max-h-[240px] list-none gap-1.5 overflow-y-auto p-0">
          {found.map((s) => (
            <li key={s.id}>
              <button
                type="button"
                className="flex w-full items-center gap-2.5 rounded-md border border-border bg-card px-2.5 py-2 text-left hover:border-navy"
                onClick={() => {
                  onChange(s);
                  setOpen(false);
                  setQ("");
                }}
              >
                <Icon36 s={s} />
                <span className="min-w-0 flex-1">
                  <b className="block truncate text-13">{s.name}</b>
                  <span className="block truncate text-12 text-muted">
                    {s.tagline}
                  </span>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      <button
        type="button"
        className="w-fit border-0 bg-transparent p-0 text-12 text-muted underline"
        onClick={() => {
          setOpen(false);
          setQ("");
        }}
      >
        첨부 안 하기
      </button>
    </div>
  );
}
