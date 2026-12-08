"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { inputClass } from "@/components/ui/field";
import { boxClass } from "@/components/ui/box";
import { MiniButton } from "@/components/ui/MiniButton";
import { Note } from "@/components/ui/Note";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import {
  EVENT_LIMIT,
  EVENT_TITLE_MAX,
  eventKindLabel,
  type AnalyticsEvent,
} from "@/domain/reportEvents";
import {
  EVENT_WINDOW_DAYS,
  kstToday,
  reasonText,
} from "@/domain/creatorReport";
import { cx } from "@/lib/cx";
import type { ReportScope } from "./useReport";
import { useReportEvents, type EventComparison } from "./useReportEvents";

const range = (r: { from: string; to: string }) =>
  `${r.from.slice(5)} ~ ${r.to.slice(5)}`;

function CompareTable({ result }: { result: EventComparison }) {
  return (
    <div className={cx(boxClass, "overflow-x-auto shadow-card")}>
      <table className="w-full border-collapse text-14">
        <thead>
          <tr className="text-left text-12 font-semibold text-muted">
            <th className="px-4 py-2.5 font-semibold">지표</th>
            <th className="px-3 py-2.5 text-right font-semibold">
              이전 {EVENT_WINDOW_DAYS}일
              <span className="block font-normal">{range(result.before)}</span>
            </th>
            <th className="px-3 py-2.5 text-right font-semibold">
              이후 {EVENT_WINDOW_DAYS}일
              <span className="block font-normal">{range(result.after)}</span>
            </th>
            <th className="px-4 py-2.5 text-right font-semibold">변화</th>
          </tr>
        </thead>
        <tbody>
          {result.rows.map((r, i) => (
            <tr
              key={r.key}
              className={cx(
                "border-t border-light",
                i === 4 && "border-border",
              )}
            >
              <th className="px-4 py-2.5 text-left font-medium">{r.label}</th>
              <td className="px-3 py-2.5 text-right tabular-nums">
                {r.before}
              </td>
              <td className="px-3 py-2.5 text-right tabular-nums">{r.after}</td>
              <td className="px-4 py-2.5 text-right text-text-2 tabular-nums">
                {r.change}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function AddForm({
  onSave,
  onCancel,
}: {
  onSave: (title: string, date: string) => Promise<string | null>;
  onCancel: () => void;
}) {
  const today = kstToday();
  const [title, setTitle] = useState("");
  const [date, setDate] = useState(today);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  return (
    <form
      className={cx(boxClass, "flex flex-wrap items-end gap-3 p-4")}
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        const err = await onSave(title, date);
        setBusy(false);
        if (err) setError(err);
        else onCancel();
      }}
    >
      <label className="flex min-w-0 flex-1 basis-48 flex-col gap-1.5 text-13 font-semibold">
        제목
        <input
          value={title}
          maxLength={EVENT_TITLE_MAX}
          onChange={(e) => setTitle(e.target.value)}
          placeholder="예) 신규 기능 출시"
          className={inputClass}
        />
      </label>
      <label className="flex flex-col gap-1.5 text-13 font-semibold">
        날짜
        <input
          type="date"
          value={date}
          max={today}
          onChange={(e) => setDate(e.target.value)}
          className={cx(inputClass, "w-auto")}
        />
      </label>
      <div className="flex gap-2">
        <Button type="submit" disabled={busy}>
          {busy ? "추가 중…" : "추가"}
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          취소
        </Button>
      </div>
      {error && (
        <p role="alert" className="m-0 basis-full text-13 text-wine">
          {error}
        </p>
      )}
    </form>
  );
}

/**
 * 이벤트 분석: 기준 날짜의 이전 7일과 이후 7일(당일 제외)을 비교한다.
 * 개별 분석은 서비스에 기록한 이벤트(직접·자동)를 골라서, 전체 분석은 날짜를 골라서 내 모든 서비스 합산으로 본다.
 */
export function ReportEvents({
  scope,
  serviceId,
  registered,
}: {
  scope: ReportScope;
  serviceId: number | null;
  registered: string | null;
}) {
  const e = useReportEvents(scope, serviceId, registered);
  const [adding, setAdding] = useState(false);
  const [toDelete, setToDelete] = useState<AnalyticsEvent | null>(null);
  const each = scope === "each";
  return (
    <section aria-label="이벤트 분석" className="grid gap-3">
      <div className="flex min-h-ctl-sm items-center justify-between gap-3">
        <h2 className="m-0 text-18 font-bold">이벤트 분석</h2>
        {each && !adding && (
          <Button
            size="sm"
            variant="ghost"
            disabled={e.full}
            onClick={() => setAdding(true)}
          >
            {e.full ? `이벤트 ${EVENT_LIMIT}개 가득 참` : "이벤트 추가"}
          </Button>
        )}
      </div>
      {each && adding && (
        <AddForm
          onSave={(title, date) => e.save({ title, date })}
          onCancel={() => setAdding(false)}
        />
      )}
      {each ? (
        e.listError ? (
          <Note role="alert" tone="wine">
            {e.listError}
          </Note>
        ) : e.listLoading ? (
          <p className="m-0 py-6 text-center text-muted">불러오는 중…</p>
        ) : e.items.length === 0 ? (
          <p className="m-0 py-6 text-center text-14 text-muted">
            기록한 이벤트가 없어요.
          </p>
        ) : (
          <ul
            className={cx(
              boxClass,
              "m-0 max-h-60 list-none divide-y divide-light overflow-y-auto p-0 shadow-card",
            )}
          >
            {e.items.map((ev) => (
              <li
                key={ev.key}
                className={cx(
                  "flex items-center gap-2 pr-2",
                  e.eventKey === ev.key && "bg-light",
                )}
              >
                <button
                  type="button"
                  aria-pressed={e.eventKey === ev.key}
                  onClick={() => e.setEventKey(ev.key)}
                  className="flex min-w-0 flex-1 cursor-pointer items-baseline gap-3 px-4 py-2.5 text-left text-14"
                >
                  <span className="shrink-0 text-muted tabular-nums">
                    {ev.date}
                  </span>
                  <span
                    className={cx(
                      "min-w-0 truncate",
                      e.eventKey === ev.key && "font-bold",
                    )}
                  >
                    {ev.title}
                  </span>
                  {ev.kind === "AUTO" && (
                    <span className="shrink-0 text-12 text-muted">
                      {eventKindLabel(ev)}
                    </span>
                  )}
                </button>
                {ev.editable && (
                  <MiniButton onClick={() => setToDelete(ev)}>삭제</MiniButton>
                )}
              </li>
            ))}
          </ul>
        )
      ) : (
        <label className="flex flex-wrap items-center gap-3 text-14 font-semibold">
          기준 날짜
          <input
            type="date"
            value={e.date}
            max={e.lastDate}
            onChange={(ev) => e.setDate(ev.target.value)}
            className={cx(inputClass, "w-auto")}
          />
        </label>
      )}
      {e.comparing && (
        <p className="m-0 py-4 text-center text-muted">불러오는 중…</p>
      )}
      {e.compareError && (
        <Note role="alert" tone="wine">
          {e.compareError}
        </Note>
      )}
      {e.reason && <Note>{reasonText(e.reason)}</Note>}
      {e.result && <CompareTable result={e.result} />}
      {toDelete && (
        <ConfirmDeleteModal
          title="이벤트를 삭제할까요?"
          body={`"${toDelete.title}" 이벤트를 삭제해요. 성과 값은 바뀌지 않아요.`}
          onConfirm={() => e.remove(toDelete.id)}
          onClose={() => setToDelete(null)}
        />
      )}
    </section>
  );
}
