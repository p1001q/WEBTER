"use client";

import { useState } from "react";
import type { Comment, Review, Service } from "@/api/types";
import { Icon, type IconName } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { fmtDate } from "@/domain/format";
import { cx } from "@/lib/cx";
import { inListTransition } from "@/lib/listTransition";

type Order = "latest" | "oldest" | "recommended";

const text =
  "m-0 mt-1.5 text-14 leading-[1.7] whitespace-pre-line text-[#3a3a3a] [overflow-wrap:anywhere]";

/** 평가별 아이콘·색(리뷰 목록 항목과 같은 규칙) */
const RATE: Record<string, { icon: IconName; ink: string; label: string }> = {
  up: { icon: "heart", ink: "text-like", label: "좋아요" },
  down: { icon: "heartBroken", ink: "text-sorry", label: "아쉬워요" },
  none: { icon: "minus", ink: "text-ink", label: "미설정" },
};

function Tag({
  icon,
  children,
}: {
  icon?: IconName;
  children: React.ReactNode;
}) {
  return (
    <span className="inline-flex h-5 items-center gap-1 rounded-sm bg-light px-1.5 text-11 font-semibold text-text-2">
      {icon && <Icon name={icon} size={11} stroke={2} />}
      {children}
    </span>
  );
}

type Row = {
  id: string;
  date: string;
  service: Service;
  to: "reviews" | "comments";
  body: string;
  rate?: string;
  /** 리뷰가 받은 추천 수(댓글은 없다) */
  recommends?: number;
  tags: React.ReactNode;
};

/**
 * 마이페이지의 내가 쓴 리뷰·댓글. 날짜별로 묶어 위에 날짜를 보이고, 항목을 누르면 그 서비스 상세의
 * 해당 리뷰·댓글로 이동해 강조한다(수정·삭제는 거기서 한다). 최신순·과거순으로 바꿀 수 있다.
 */
export function MyActivityList({
  kind,
  reviews = [],
  comments = [],
  service,
}: {
  kind: "reviews" | "comments";
  reviews?: Review[];
  comments?: Comment[];
  service: (id: string) => Service | undefined;
}) {
  const [order, setOrder] = useState<Order>("latest");
  const rows: Row[] =
    kind === "reviews"
      ? reviews.flatMap((r) => {
          const s = service(r.sid);
          if (!s) return [];
          return {
            id: r.id,
            date: r.date,
            service: s,
            to: "reviews" as const,
            body: r.text,
            rate: r.a.kind === "maker" ? undefined : r.rate || "none",
            recommends: r.votes?.up ?? 0,
            tags: (
              <>
                {r.a.kind === "anon" && <Tag icon="eyeOff">익명</Tag>}
                {r.a.kind === "maker" && <Tag>제작자 리뷰</Tag>}
              </>
            ),
          };
        })
      : comments.flatMap((c) => {
          const s = service(c.sid);
          if (!s) return [];
          return {
            id: c.id,
            date: c.date,
            service: s,
            to: "comments" as const,
            body: c.text,
            tags: (
              <>
                {c.parent && <Tag icon="cornerDownRight">답글</Tag>}
                {c.a.kind === "anon" && <Tag icon="eyeOff">익명</Tag>}
                {c.edited && <Tag>수정됨</Tag>}
              </>
            ),
          };
        });
  const sorted = [...rows].sort((a, b) =>
    order === "oldest"
      ? a.date.localeCompare(b.date)
      : order === "recommended"
        ? (b.recommends ?? 0) - (a.recommends ?? 0) ||
          b.date.localeCompare(a.date)
        : b.date.localeCompare(a.date),
  );
  // 추천순은 날짜와 상관없는 순서라 날짜 제목 없이 한 묶음으로 보인다
  const groups: { date: string | null; rows: Row[] }[] = [];
  for (const r of sorted) {
    const last = groups[groups.length - 1];
    if (order === "recommended") {
      if (last) last.rows.push(r);
      else groups.push({ date: null, rows: [r] });
    } else if (last && last.date === r.date) last.rows.push(r);
    else groups.push({ date: r.date, rows: [r] });
  }
  return (
    <div data-component="my-activity">
      <div className="flex justify-start pb-3">
        <SegmentedControl<Order>
          label="정렬"
          value={order}
          onChange={(v) => inListTransition(() => setOrder(v))}
          options={
            kind === "reviews"
              ? [
                  ["latest", "최신순"],
                  ["oldest", "과거순"],
                  ["recommended", "추천순"],
                ]
              : [
                  ["latest", "최신순"],
                  ["oldest", "과거순"],
                ]
          }
        />
      </div>
      {groups.map((g) => (
        <section key={g.date ?? "all"} className="mb-6">
          {g.date && (
            <h3 className="m-0 mb-1 border-b border-border pb-2 text-15 font-bold">
              {fmtDate(g.date)}
            </h3>
          )}
          <ul className="m-0 list-none p-0">
            {g.rows.map((r) => {
              const rate = r.rate ? RATE[r.rate] : null;
              return (
                <li key={r.id} data-my-comment={r.id}>
                  <RouteLink
                    to="detail"
                    params={{
                      id: r.service.id,
                      tab: r.to,
                      focus: `${r.to === "reviews" ? "review" : "comment"}-${r.id}`,
                    }}
                    className="-mx-3 flex items-start gap-4 rounded-md border-b border-light px-3 py-4 transition-colors hover:bg-light"
                  >
                    <ServiceIcon s={r.service} size={44} />
                    <span className="block min-w-0 flex-1">
                      <span className="flex flex-wrap items-center gap-1.5 font-bold">
                        {rate && (
                          <span
                            className={cx("inline-flex", rate.ink)}
                            role="img"
                            aria-label={rate.label}
                            title={rate.label}
                          >
                            <Icon
                              name={rate.icon}
                              size={16}
                              stroke={2}
                              fill={r.rate === "up" || r.rate === "down"}
                            />
                          </span>
                        )}
                        {r.service.name}
                        {r.recommends !== undefined && (
                          <span
                            className="inline-flex items-center gap-1 text-12 font-medium text-text-3 tabular-nums"
                            aria-label={`추천 ${r.recommends}`}
                            title="받은 추천"
                          >
                            <Icon name="thumbUp" size={13} stroke={2} />
                            {r.recommends}
                          </span>
                        )}
                      </span>
                      <span className={cx(text, "flex items-start gap-1.5")}>
                        <span className="mt-[3px] inline-flex shrink-0 gap-1">
                          {r.tags}
                        </span>
                        <span>{r.body}</span>
                      </span>
                    </span>
                  </RouteLink>
                </li>
              );
            })}
          </ul>
        </section>
      ))}
    </div>
  );
}
