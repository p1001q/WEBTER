"use client";

import { useState } from "react";
import { realAuth } from "@/api/auth/config";
import { boxClass } from "@/components/ui/box";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { Icon } from "@/components/ui/Icon";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { useWt } from "@/providers/context";
import { Tabs } from "@/components/ui/Tabs";
import {
  COUNT_METRICS,
  NO_DATA_TEXT,
  PRESETS,
  RATE_METRICS,
  dailySeries,
  earliestRegistered,
  fmtCount,
  rateBasis,
  rateOf,
  rateText,
  sumPoints,
  type Dashboard,
  type Days,
  type TargetService,
} from "@/domain/creatorReport";
import { cx } from "@/lib/cx";
import { ReportChart } from "./ReportChart";
import { ReportQuality } from "./ReportQuality";
import { ReportCampaigns } from "./ReportCampaigns";
import { ReportEvents } from "./ReportEvents";
import { useReport, type ReportScope } from "./useReport";

const SCOPES = [
  ["each", "개별 분석"],
  ["all", "전체 분석"],
] as const;

const statCard = cx(boxClass, "px-4 py-3.5 shadow-card");

function Metrics({
  data,
  registered,
}: {
  data: Dashboard;
  registered: string | null;
}) {
  const daily = data.series?.daily ?? [];
  return (
    <>
      <section aria-label="일별 추이" className="grid gap-3">
        <h2 className="m-0 text-18 font-bold">일별 추이</h2>
        <div className="grid gap-3 sm:grid-cols-2">
          {COUNT_METRICS.map(([key, label]) => {
            const points = dailySeries(daily, key, registered);
            const total = sumPoints(points);
            return (
              <div key={key} className={statCard}>
                <div className="text-13 text-muted">{label}</div>
                <div className="mt-1 mb-3 text-[26px] font-extrabold tracking-[-0.02em]">
                  {total === null ? (
                    <span className="text-18 font-semibold text-muted">
                      {NO_DATA_TEXT}
                    </span>
                  ) : (
                    fmtCount(total)
                  )}
                </div>
                <ReportChart points={points} label={label} />
              </div>
            );
          })}
        </div>
      </section>
      <section aria-label="이동률" className="grid gap-3">
        <h2 className="m-0 text-18 font-bold">이동률</h2>
        <div className="grid gap-3 sm:grid-cols-3">
          {RATE_METRICS.map(([key, label]) => {
            const r = rateOf(data.current, key);
            const text = rateText(r);
            return (
              <div key={key} className={statCard}>
                <div className="text-13 text-muted">{label}</div>
                <div
                  className={cx(
                    "mt-1",
                    text === NO_DATA_TEXT
                      ? "text-18 leading-[39px] font-semibold text-muted"
                      : "text-[26px] font-extrabold tracking-[-0.02em]",
                  )}
                >
                  {text}
                </div>
                <div className="mt-0.5 min-h-[18px] text-12 text-text-3 tabular-nums">
                  {rateBasis(r)}
                </div>
              </div>
            );
          })}
        </div>
      </section>
    </>
  );
}

function ServicePicker({
  services,
  value,
  onChange,
}: {
  services: readonly TargetService[];
  value: number | null;
  onChange: (id: number) => void;
}) {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const full = (id: number) => wt.services.find((x) => x.id === String(id));
  const row = (s: TargetService, pressed?: boolean) => {
    const svc = full(s.id);
    return (
      <>
        {svc ? (
          <ServiceIcon s={svc} size={32} />
        ) : (
          <span className="inline-grid size-8 shrink-0 place-items-center rounded-md bg-light text-13 font-bold">
            {s.name.slice(0, 1)}
          </span>
        )}
        <span className="min-w-0 flex-1 truncate text-left text-14 font-semibold">
          {s.name}
        </span>
        {pressed !== undefined && (
          <Icon name={pressed ? "chevUp" : "chevDown"} size={16} />
        )}
      </>
    );
  };
  const current = services.find((s) => s.id === value) ?? services[0];
  return (
    <div className="relative w-[280px] max-w-full">
      <button
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label="서비스 선택"
        onClick={() => setOpen((o) => !o)}
        className="flex w-full items-center gap-2.5 rounded-md border border-border bg-field px-2.5 py-2"
      >
        {row(current, open)}
      </button>
      {open && (
        <ul
          role="listbox"
          className="absolute top-full left-0 z-20 mt-1 grid max-h-[320px] w-full list-none gap-0.5 overflow-y-auto rounded-md border border-border bg-card p-1 shadow-pop"
        >
          {services.map((s) => (
            <li key={s.id} role="option" aria-selected={s.id === value}>
              <button
                type="button"
                className={cx(
                  "flex w-full items-center gap-2.5 rounded-md border-0 bg-transparent px-2 py-1.5 hover:bg-light",
                  s.id === value && "bg-light",
                )}
                onClick={() => {
                  onChange(s.id);
                  setOpen(false);
                }}
              >
                {row(s)}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** 마이페이지 리포트: 개별 서비스·전체 서비스의 일별 추이와 이동률, 이벤트 전후 비교 */
export function ReportPanel() {
  const r = useReport();
  if (!realAuth)
    return (
      <Note>
        리포트는 서버와 연결된 환경에서만 볼 수 있어요. 현재는 목업 환경이라
        표시할 실제 집계가 없습니다.
      </Note>
    );
  if (r.targetError)
    return (
      <Note role="alert" tone="wine">
        {r.targetError}
      </Note>
    );
  if (!r.targets)
    return <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>;
  if (r.services.length === 0)
    return (
      <EmptyState
        title="리포트를 볼 서비스가 없어요"
        desc="개인으로 서비스를 등록하면 조회·이용 추이를 볼 수 있어요."
        icon="plus"
      />
    );

  const picked =
    r.scope === "each"
      ? r.services.filter((s) => s.id === r.serviceId)
      : r.services;
  const registered = earliestRegistered(picked);
  return (
    <div className="flex flex-col gap-5">
      <Tabs<ReportScope>
        sub
        value={r.scope}
        onChange={r.setScope}
        items={SCOPES}
      />
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          {r.scope === "each" && (
            <ServicePicker
              services={r.services}
              value={r.serviceId}
              onChange={r.setServiceId}
            />
          )}
          <SegmentedControl<`${Days}`>
            label="기간"
            value={`${r.days}`}
            onChange={(v) => r.setDays(Number(v) as Days)}
            options={PRESETS.map((d) => [`${d}`, `최근 ${d}일`] as const)}
          />
        </div>
        <Button
          size="sm"
          variant="ghost"
          disabled={r.exporting || !r.data}
          onClick={r.download}
        >
          {r.exporting ? "만드는 중…" : "PDF 내려받기"}
        </Button>
      </div>
      {r.exportError && (
        <Note role="alert" tone="wine">
          {r.exportError}
        </Note>
      )}
      {r.error && (
        <Note role="alert" tone="wine">
          {r.error}
        </Note>
      )}
      {r.loading && !r.data && !r.error && (
        <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>
      )}
      {r.data && (
        <div
          className={cx("flex flex-col gap-5", r.loading && "opacity-60")}
          aria-busy={r.loading}
        >
          <Metrics
            data={r.data}
            registered={earliestRegistered(r.data.targets)}
          />
        </div>
      )}
      {r.scope === "each" && r.serviceId && r.data && !r.loading && (
        <ReportCampaigns
          serviceId={r.serviceId}
          from={r.data.period.from}
          to={r.data.period.to}
        />
      )}
      <ReportEvents
        key={`${r.scope}:${r.serviceId}`}
        scope={r.scope}
        serviceId={r.serviceId}
        registered={registered}
      />
      {r.scope === "each" && r.serviceId && (
        <ReportQuality serviceId={r.serviceId} />
      )}
    </div>
  );
}
