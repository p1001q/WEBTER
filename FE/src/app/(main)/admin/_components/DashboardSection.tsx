"use client";

import { useState } from "react";
import { adminApi, type Dashboard } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { DASHBOARD_RANGES, type DashboardRange } from "@/domain/admin";
import { AnalyticsLinks } from "./AnalyticsLinks";
import { Stat } from "./AdminParts";
import { AdminQuery } from "./AdminShared";
import type { Go } from "./sections";

/** 날짜별 신규 회원·서비스. 막대 길이는 구간 안 최댓값 기준이고, 실제 수치는 숫자로도 보인다 */
function Trend({ points }: { points: Dashboard["trend"] }) {
  const max = Math.max(
    1,
    ...points.flatMap((p) => [p.newMembers, p.newServices]),
  );
  const total = (key: "newMembers" | "newServices") =>
    points.reduce((sum, p) => sum + p[key], 0);
  return (
    <div className={`${boxClass} grid gap-3 p-4`}>
      <h3 className="m-0 text-16 font-bold">신규 회원·서비스 추이</h3>
      <p className="m-0 text-13 text-muted">
        기간 합계: 신규 회원 {total("newMembers").toLocaleString("ko-KR")}명 ·
        신규 서비스 {total("newServices").toLocaleString("ko-KR")}개 (한국 시간
        기준 일별)
      </p>
      <div className="max-h-[360px] overflow-y-auto">
        <table className="w-full border-collapse text-13">
          <thead>
            <tr className="text-left text-muted">
              <th scope="col" className="w-24 py-1">
                날짜
              </th>
              <th scope="col" className="py-1">
                신규 회원
              </th>
              <th scope="col" className="py-1">
                신규 서비스
              </th>
            </tr>
          </thead>
          <tbody>
            {points.map((p) => (
              <tr key={p.date}>
                <td className="py-0.5 font-mono">{p.date.slice(5)}</td>
                <td>
                  <Bar value={p.newMembers} max={max} tone="bg-navy" />
                </td>
                <td>
                  <Bar value={p.newServices} max={max} tone="bg-butter-ink" />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

function Bar({
  value,
  max,
  tone,
}: {
  value: number;
  max: number;
  tone: string;
}) {
  return (
    <span className="flex items-center gap-2">
      <span
        className={`inline-block h-2 rounded-pill ${tone}`}
        style={{ width: `${(value / max) * 60}%`, minWidth: value ? 4 : 0 }}
        aria-hidden
      />
      <span className="font-mono">{value}</span>
    </span>
  );
}

export function DashboardSection({ go }: { go: Go }) {
  const [range, setRange] = useState<DashboardRange>("7d");
  return (
    <div className="grid gap-5">
      <div
        className="flex flex-wrap items-center gap-2"
        role="group"
        aria-label="기간 선택"
      >
        {DASHBOARD_RANGES.map((r) => (
          <Button
            key={r.value}
            size="sm"
            variant={range === r.value ? "primary" : "ghost"}
            aria-pressed={range === r.value}
            onClick={() => setRange(r.value)}
          >
            {r.label}
          </Button>
        ))}
      </div>
      <AdminQuery key={range} load={() => adminApi.dashboard(range)}>
        {(d) => (
          <>
            <section className="grid gap-3" aria-label="처리할 일">
              <h2 className="m-0 text-18 font-bold">처리할 일</h2>
              <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
                <Stat
                  label="미처리 신고 대상"
                  value={d.pending.openReportTargets}
                  tone="warn"
                  onClick={() => go("reports", { status: "ACTIVE" })}
                />
                <Stat
                  label="임시 비공개"
                  value={d.pending.temporarilyHidden}
                  tone="warn"
                  onClick={() => go("reports", { tab: "hidden" })}
                />
                <Stat
                  label="미답변 문의"
                  value={d.pending.unansweredInquiries}
                  tone="warn"
                  onClick={() => go("inquiries")}
                />
                <Stat
                  label="신규 건의"
                  value={d.pending.newSuggestions}
                  tone="warn"
                  onClick={() => go("community", { board: "SUGGESTION" })}
                />
              </div>
              <p className="m-0 text-13 text-muted">
                미처리 신고는 총 {d.pending.openReports}건이에요. 숫자를 누르면
                해당 목록으로 이동해요.
              </p>
            </section>
            <section className="grid gap-3" aria-label="전체 현황">
              <h2 className="m-0 text-18 font-bold">전체 현황</h2>
              <div className="grid grid-cols-2 gap-3 md:grid-cols-5">
                <Stat
                  label="회원"
                  value={d.totals.members}
                  onClick={() => go("members")}
                />
                <Stat
                  label="서비스"
                  value={d.totals.services}
                  onClick={() => go("services")}
                />
                <Stat
                  label="팀"
                  value={d.totals.teams}
                  onClick={() => go("teams")}
                />
                <Stat
                  label="모음터"
                  value={d.totals.collections}
                  onClick={() => go("collections")}
                />
                <Stat
                  label="소통터 게시글"
                  value={d.totals.communityPosts}
                  onClick={() => go("community")}
                />
              </div>
            </section>
            <Trend points={d.trend} />
          </>
        )}
      </AdminQuery>
      <AnalyticsLinks />
    </div>
  );
}
