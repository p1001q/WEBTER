"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import {
  counterClass,
  inputClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { MiniButton } from "@/components/ui/MiniButton";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import {
  EVENT_DESC_MAX,
  EVENT_LIMIT,
  EVENT_NOTICES,
  EVENT_TITLE_MAX,
  WINDOW_STATE_TEXT,
  beforeRegistration,
  compareReasonText,
  eventFormError,
  eventKindLabel,
  eventWindowLabels,
  groupByDate,
  type AnalyticsEvent,
  type EventInput,
  type EventWindow,
} from "@/domain/analyticsEvents";
import { kstToday, type TargetService } from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";
import { CompareRowsTable } from "./CompareRowsTable";
import {
  CHART_COLORS,
  DailyLineChart,
  Legend,
  type ChartBand,
} from "./CreatorCharts";
import {
  CHART_DAYS,
  useAnalyticsEvents,
  type ChartDays,
  type CompareMode,
} from "./useAnalyticsEvents";

const card = "rounded-lg border border-border bg-card p-4";
const h3 = "m-0 text-16 font-bold";

/** 마커 표시: 직접 기록은 채운 점, 자동 기록은 빈 점(그래프와 같은 표시) */
function Dot({ kind }: { kind: AnalyticsEvent["kind"] }) {
  return (
    <span
      aria-hidden
      className={cx(
        "mt-[6px] inline-block size-2.5 shrink-0 rounded-full border",
        kind === "CUSTOM" ? "border-ink bg-ink" : "border-muted bg-card",
      )}
    />
  );
}

const eventLabel = (e: AnalyticsEvent) =>
  `${e.date} ${e.title}${e.kind === "AUTO" ? " (자동 기록)" : ""}`;

/**
 * 분석 이벤트: 본인 개인 서비스에 제목·날짜·설명을 기록하고, 성과 그래프에 표시하며, 이벤트 전후 7일(당일 제외)이나
 * 두 이벤트 이후 같은 길이 구간을 비교한다. 비교 값과 구간 판단은 서버가 계산한 것을 그대로 보여 준다.
 */
export function AnalyticsEventsPanel({
  services,
}: {
  services: TargetService[];
}) {
  const [picked, setPicked] = useState<number | null>(null);
  const serviceId =
    picked !== null && services.some((s) => s.id === picked)
      ? picked
      : (services[0]?.id ?? null);
  const a = useAnalyticsEvents(serviceId);
  const [form, setForm] = useState<{ editing: number | null } | null>(null);
  const [toDelete, setToDelete] = useState<AnalyticsEvent | null>(null);
  const today = kstToday();

  if (services.length === 0)
    return (
      <EmptyState
        title="이벤트를 기록할 개인 서비스가 없어요"
        desc="개인으로 서비스를 등록하면 업데이트·홍보 같은 이벤트를 기록하고 전후 성과를 비교할 수 있어요."
        icon="plus"
      />
    );

  const list = a.list;
  const registered = list?.registeredDate ?? null;
  const ctx = a.result?.context ?? null;
  const labels = ctx ? eventWindowLabels(ctx) : null;
  const bands: ChartBand[] =
    ctx && labels
      ? [
          {
            from: ctx.base.from,
            to: ctx.base.to,
            label: labels.base.replace("이벤트 ", ""),
            tone: "base",
          },
          {
            from: ctx.current.from,
            to: ctx.current.to,
            label: labels.current.replace("이벤트 ", ""),
            tone: "cur",
          },
        ]
      : [];
  const daily = a.chart?.series?.daily ?? [];
  const marks = groupByDate(
    a.items,
    daily[0]?.day,
    daily[daily.length - 1]?.day,
  );
  const full = !!list && list.customCount >= EVENT_LIMIT;
  const editingEvent =
    form && form.editing !== null
      ? (a.items.find((e) => e.kind === "CUSTOM" && e.id === form.editing) ??
        null)
      : null;

  return (
    <div className="flex flex-col gap-4">
      <section
        className={cx(card, "flex flex-wrap items-center gap-x-4 gap-y-2")}
        aria-label="이벤트를 기록할 서비스"
      >
        <label className="flex min-w-0 flex-1 flex-col gap-1.5 text-13 font-semibold sm:max-w-sm">
          서비스
          <select
            value={serviceId ?? ""}
            onChange={(e) => {
              setPicked(Number(e.target.value));
              setForm(null);
              a.clearCompare();
            }}
            className={selectClass}
          >
            {services.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </label>
        <p className="m-0 min-w-0 flex-1 basis-60 text-13 text-muted">
          내가 개인으로 등록한 서비스에만 기록할 수 있어요. 이벤트 기록은
          무료이고, 성과 집계 값은 바뀌지 않아요.
        </p>
      </section>

      <section className={card} aria-label="성과 그래프와 이벤트">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h3 className={h3}>성과 그래프</h3>
          <SegmentedControl<`${ChartDays}`>
            label="그래프 기간"
            value={`${a.chartDays}`}
            onChange={(v) => a.setChartDays(Number(v) as ChartDays)}
            options={CHART_DAYS.map(
              (d) => [`${d}` as `${ChartDays}`, `최근 ${d}일`] as const,
            )}
          />
        </div>
        {a.chartError && (
          <Note role="alert" tone="wine">
            {a.chartError}
          </Note>
        )}
        {a.chartLoading && !a.chart && !a.chartError && (
          <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>
        )}
        {daily.length > 0 && (
          <div>
            <DailyLineChart
              rows={daily}
              markers={[]}
              events={marks}
              bands={bands}
            />
            <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1">
              <Legend
                items={[
                  [CHART_COLORS.views, "상세 조회(공식)"],
                  [CHART_COLORS.launches, "이용하기 클릭 수(공식)"],
                ]}
              />
              <span className="inline-flex items-center gap-1.5 text-12 text-muted">
                <span
                  aria-hidden
                  className="inline-block size-2.5 rounded-full border border-ink bg-ink"
                />
                직접 기록
              </span>
              <span className="inline-flex items-center gap-1.5 text-12 text-muted">
                <span
                  aria-hidden
                  className="inline-block size-2.5 rounded-full border border-muted bg-card"
                />
                자동 기록(버전 업데이트)
              </span>
            </div>
            <p className="m-0 mt-2 text-12 text-muted">
              같은 날짜의 이벤트는 하나로 묶어 표시해요. 비교한 구간은 옅은
              색으로 칠해져요. 선택한 기간 밖의 이벤트는 아래 목록에서 볼 수
              있어요.
            </p>
          </div>
        )}
      </section>

      <section className={card} aria-label="분석 이벤트 목록">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h3 className={h3}>
            이벤트{" "}
            <span className="text-13 font-normal text-muted tabular-nums">
              {list
                ? `${list.customCount} / ${list.limit}`
                : `- / ${EVENT_LIMIT}`}
            </span>
          </h3>
          {!form && (
            <Button
              size="sm"
              variant="ghost"
              disabled={!list || full}
              onClick={() => setForm({ editing: null })}
            >
              이벤트 추가
            </Button>
          )}
        </div>
        {full && !form && (
          <p className="m-0 mb-3 text-13 text-butter-ink">
            이벤트는 서비스당 최대 {EVENT_LIMIT}개까지 기록할 수 있어요. 필요
            없는 이벤트를 지우면 다시 추가할 수 있어요.
          </p>
        )}
        {form && (
          <EventForm
            key={form.editing ?? "new"}
            initial={editingEvent}
            registeredDate={registered}
            today={today}
            onCancel={() => setForm(null)}
            onSave={async (v) => {
              const err = await a.save(v, form.editing);
              if (!err) setForm(null);
              return err;
            }}
          />
        )}
        {a.listError && (
          <Note role="alert" tone="wine" className="mb-3">
            {a.listError}
          </Note>
        )}
        {a.listLoading && !list && (
          <p className="m-0 py-6 text-center text-muted">불러오는 중…</p>
        )}
        {list && a.items.length === 0 && !form && (
          <p className="m-0 py-6 text-center text-13 text-muted">
            아직 기록한 이벤트가 없어요. 리뉴얼·광고·커뮤니티 홍보처럼 성과가
            달라질 만한 일을 날짜와 함께 남겨 보세요.
          </p>
        )}
        {a.items.length > 0 && (
          <ul className="m-0 flex max-h-[420px] list-none flex-col overflow-y-auto p-0">
            {a.items.map((e) => (
              <li
                key={e.key}
                className="flex items-start gap-3 border-t border-border py-2.5 first:border-t-0"
              >
                <Dot kind={e.kind} />
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                    <span className="text-13 tabular-nums text-text-2">
                      {e.date}
                    </span>
                    <b className="min-w-0 break-words text-14">{e.title}</b>
                    <span className="text-12 text-muted">
                      {e.kind === "AUTO"
                        ? `${eventKindLabel(e)} · ${e.version ?? "버전"} · 수정 불가`
                        : eventKindLabel(e)}
                    </span>
                  </div>
                  {e.description && (
                    <p className="m-0 mt-0.5 whitespace-pre-line break-words text-13 text-text-2">
                      {e.description}
                    </p>
                  )}
                  {registered && beforeRegistration(e.date, registered) && (
                    <p className="m-0 mt-0.5 text-12 text-butter-ink">
                      서비스 등록일({registered}) 이전이라 이때의 실제 성과
                      데이터는 없어요.
                    </p>
                  )}
                </div>
                {e.editable ? (
                  <div className="flex shrink-0 items-center">
                    <MiniButton onClick={() => setForm({ editing: e.id })}>
                      수정
                    </MiniButton>
                    <MiniButton onClick={() => setToDelete(e)}>삭제</MiniButton>
                  </div>
                ) : (
                  <span className="w-[58px] shrink-0 text-right text-12 text-placeholder">
                    -
                  </span>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section
        className={cx(card, "flex flex-col gap-3")}
        aria-label="이벤트 기준 비교"
      >
        <h3 className={h3}>이벤트 전후 비교</h3>
        <SegmentedControl<CompareMode>
          label="비교 방식"
          value={a.mode}
          onChange={(m) => {
            a.setMode(m);
            a.clearCompare();
          }}
          options={[
            ["around", "이벤트 전후 7일"],
            ["pair", "두 이벤트 이후 7일"],
          ]}
        />
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <EventSelect
            label={a.mode === "pair" ? "이벤트 A(기준)" : "이벤트"}
            value={a.eventKey}
            items={a.items}
            onChange={a.setEventKey}
          />
          {a.mode === "pair" ? (
            <EventSelect
              label="이벤트 B(현재)"
              value={a.otherKey}
              items={a.items}
              onChange={a.setOtherKey}
            />
          ) : (
            <div />
          )}
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <Button
            size="sm"
            disabled={!!a.compareFormError || a.comparing}
            onClick={a.runCompare}
          >
            {a.comparing ? "비교하는 중…" : "비교하기"}
          </Button>
          {a.compareFormError && a.eventKey && (
            <span role="alert" className="text-13 text-wine">
              {a.compareFormError}
            </span>
          )}
        </div>
        <ul className="m-0 list-disc pl-5 text-12 text-muted">
          {EVENT_NOTICES.map((n) => (
            <li key={n}>{n}</li>
          ))}
        </ul>

        {a.compareError && (
          <Note role="alert" tone="wine">
            {a.compareError}
          </Note>
        )}
        {ctx && labels && (
          <div className="flex flex-col gap-3 border-t border-border pt-3">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <WindowBox label={labels.base} w={ctx.base} />
              <WindowBox label={labels.current} w={ctx.current} />
              <div className="rounded-md border border-border bg-card p-3">
                <div className="text-12 text-muted">
                  {ctx.other ? "비교한 이벤트" : "기준 이벤트"}
                </div>
                <div className="mt-0.5 break-words text-14 font-semibold">
                  {ctx.event.title}
                  {ctx.other ? ` → ${ctx.other.title}` : ""}
                </div>
                <div className="text-12 text-muted tabular-nums">
                  {ctx.event.date}
                  {ctx.other ? ` → ${ctx.other.date}` : " (당일 제외)"}
                </div>
              </div>
            </div>
            {!ctx.comparable || !a.result?.comparison ? (
              <Note tone="butter">{compareReasonText(ctx.reason)}</Note>
            ) : (
              <>
                {a.result.comparison.rows.length === 0 ? (
                  <Note>비교할 서비스 데이터가 없어요.</Note>
                ) : (
                  <CompareRowsTable
                    rows={a.result.comparison.rows}
                    curLabel={labels.current}
                    prevLabel={labels.base}
                  />
                )}
                <p className="m-0 text-12 text-muted">
                  값이 없는 칸은 미수집·보관 범위 밖 등 실제 0건이 아닌
                  상태예요. 전후 차이는 관찰된 값이며 이벤트 때문이라고 단정할
                  수 없어요.
                </p>
                <div className="flex flex-wrap items-center gap-2">
                  <Button
                    variant="ghost"
                    size="sm"
                    disabled={a.exporting !== null}
                    onClick={() => a.exportAs("pdf")}
                  >
                    {a.exporting === "pdf" ? "PDF 만드는 중…" : "PDF 리포트"}
                  </Button>
                  <Button
                    variant="ghost"
                    size="sm"
                    disabled={a.exporting !== null}
                    onClick={() => a.exportAs("csv")}
                  >
                    {a.exporting === "csv" ? "CSV 만드는 중…" : "CSV 내려받기"}
                  </Button>
                  <span className="text-12 text-muted">
                    선택한 이벤트와 비교 결과가 리포트에 함께 들어가요.
                  </span>
                </div>
                {a.exportError && (
                  <Note role="alert" tone="wine">
                    {a.exportError}
                  </Note>
                )}
              </>
            )}
          </div>
        )}
      </section>

      {toDelete && (
        <ConfirmDeleteModal
          title="이벤트를 삭제할까요?"
          body={`"${toDelete.title}" 이벤트가 삭제돼요. 성과 데이터는 바뀌지 않아요.`}
          onConfirm={() => a.remove(toDelete.id)}
          onClose={() => setToDelete(null)}
        />
      )}
    </div>
  );
}

function EventSelect({
  label,
  value,
  items,
  onChange,
}: {
  label: string;
  value: string;
  items: AnalyticsEvent[];
  onChange: (key: string) => void;
}) {
  return (
    <label className="flex min-w-0 flex-col gap-1.5 text-13 font-semibold">
      {label}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className={selectClass}
      >
        <option value="">이벤트를 선택해 주세요</option>
        {items.map((e) => (
          <option key={e.key} value={e.key}>
            {eventLabel(e)}
          </option>
        ))}
      </select>
    </label>
  );
}

function WindowBox({ label, w }: { label: string; w: EventWindow }) {
  return (
    <div className="rounded-md border border-border bg-card p-3">
      <div className="text-12 text-muted">{label}</div>
      <div className="mt-0.5 text-14 font-semibold tabular-nums">
        {w.from} ~ {w.to}
      </div>
      <div
        className={cx(
          "text-12",
          w.state === "READY" ? "text-muted" : "text-butter-ink",
        )}
      >
        {WINDOW_STATE_TEXT[w.state]}
      </div>
    </div>
  );
}

function EventForm({
  initial,
  registeredDate,
  today,
  onSave,
  onCancel,
}: {
  initial: AnalyticsEvent | null;
  registeredDate: string | null;
  today: string;
  onSave: (v: EventInput) => Promise<string | null>;
  onCancel: () => void;
}) {
  const [v, setV] = useState<EventInput>({
    title: initial?.title ?? "",
    date: initial?.date ?? today,
    description: initial?.description ?? "",
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const invalid = eventFormError(v, today);
  const pre = registeredDate !== null && v.date < registeredDate;
  return (
    <form
      className="mb-3 flex flex-col gap-3 rounded-md border border-border bg-field p-3"
      aria-label={initial ? "이벤트 수정" : "이벤트 추가"}
      onSubmit={async (e) => {
        e.preventDefault();
        if (invalid || busy) return;
        setBusy(true);
        setError(await onSave(v));
        setBusy(false);
      }}
    >
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_180px]">
        <label className="flex min-w-0 flex-col gap-1.5 text-13 font-semibold">
          <span className="flex items-center">
            제목
            <span className={counterClass}>
              {[...v.title].length}/{EVENT_TITLE_MAX}
            </span>
          </span>
          <input
            className={inputClass}
            value={v.title}
            placeholder="예: 메인 화면 리뉴얼, 커뮤니티 홍보"
            onChange={(e) => setV({ ...v, title: e.target.value })}
          />
        </label>
        <label className="flex min-w-0 flex-col gap-1.5 text-13 font-semibold">
          날짜
          <input
            type="date"
            className={inputClass}
            value={v.date}
            max={today}
            min="2000-01-01"
            onChange={(e) => setV({ ...v, date: e.target.value })}
          />
        </label>
      </div>
      <label className="flex min-w-0 flex-col gap-1.5 text-13 font-semibold">
        <span className="flex items-center">
          <span>
            상세 설명 <span className="font-normal text-muted">(선택)</span>
          </span>
          <span className={counterClass}>
            {[...v.description].length}/{EVENT_DESC_MAX}
          </span>
        </span>
        <textarea
          className={cx(textareaClass, "min-h-[84px]")}
          value={v.description}
          onChange={(e) => setV({ ...v, description: e.target.value })}
        />
      </label>
      {pre && (
        <FieldMessage state="idle">
          서비스 등록일({registeredDate}) 이전 날짜예요. 기록은 할 수 있지만 이
          시기의 실제 성과 데이터는 없어요.
        </FieldMessage>
      )}
      {error && <FieldMessage state="err">{error}</FieldMessage>}
      <div className="flex flex-wrap items-center gap-2">
        <Button size="sm" type="submit" disabled={!!invalid || busy}>
          {busy ? "저장 중…" : initial ? "수정 완료" : "추가"}
        </Button>
        <Button size="sm" variant="ghost" disabled={busy} onClick={onCancel}>
          취소
        </Button>
        {invalid && v.title.trim() && (
          <span className="text-12 text-wine">{invalid}</span>
        )}
        <span className="ml-auto text-12 text-muted">
          같은 날짜에 여러 개를 기록할 수 있어요
        </span>
      </div>
    </form>
  );
}
