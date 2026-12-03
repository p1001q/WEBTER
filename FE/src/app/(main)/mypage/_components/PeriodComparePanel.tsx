"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/api/errors";
import {
  creatorAnalyticsApi,
  downloadReport,
  type DashboardQuery,
} from "@/api/real/creatorAnalyticsApi";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import {
  CATEGORY_ORDER,
  COMPARE_NOTICES,
  LIMITED_REASON,
  PRESETS,
  SOURCE_CATEGORY_LABEL,
  avgText,
  compareCellText,
  compareChangeText,
  compareRangeError,
  fmtCount,
  isRateRow,
  kstMonth,
  kstToday,
  monthError,
  monthRange,
  periodSummary,
  presetRange,
  previousMonth,
  previousRange,
  trendValueText,
  type Comparison,
} from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";
import { Legend, MonthlyTrendChart } from "./CreatorCharts";

type Mode = "previous" | "months" | "custom";

const card = "rounded-lg border border-border bg-card p-4";
const h3 = "m-0 mb-3 text-16 font-bold";

const errorText = (e: unknown): string => {
  if (e instanceof ApiError) {
    if (e.kind === "forbidden")
      return "팀 소유 서비스·컬렉션의 상세 분석은 현재 제공하지 않아요.";
    if (e.kind === "notFound") return "분석할 대상을 찾을 수 없어요.";
    if (e.kind === "auth") return "로그인이 만료됐어요. 다시 로그인해 주세요.";
    return e.message;
  }
  return "비교 정보를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.";
};

/**
 * 기간 비교(두 달·두 기간·직전 동일 길이), 월별 추이, 규칙 기반 인사이트. 값은 모두 서버가 계산한 것을 그대로 보여 주고
 * 같은 조건으로 PDF·CSV를 내려받는다. 개인 프로필에는 비교를 제공하지 않는다.
 */
export function PeriodComparePanel({ target }: { target: DashboardQuery }) {
  const thisMonth = kstMonth();
  const [mode, setMode] = useState<Mode>("previous");
  const [days, setDays] = useState<number>(30);
  const [monthB, setMonthB] = useState(thisMonth);
  const [monthA, setMonthA] = useState(previousMonth(thisMonth));
  const initial = presetRange(30);
  const initialPrev = previousRange(initial.from, initial.to);
  const [bFrom, setBFrom] = useState(initial.from);
  const [bTo, setBTo] = useState(initial.to);
  const [aFrom, setAFrom] = useState(initialPrev.from);
  const [aTo, setATo] = useState(initialPrev.to);
  const [equalDays, setEqualDays] = useState(false);
  const [applied, setApplied] = useState<DashboardQuery | null>(null);
  const [data, setData] = useState<Comparison | null>(null);
  const [loadedKey, setLoadedKey] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [exporting, setExporting] = useState<"pdf" | "csv" | null>(null);
  const [exportError, setExportError] = useState<string | null>(null);

  const profile = target.scope === "profile";
  const fieldError =
    mode === "months"
      ? (monthError(monthA) ?? monthError(monthB))
      : mode === "custom"
        ? (compareRangeError(aFrom, aTo) ?? compareRangeError(bFrom, bTo))
        : null;

  const query = applied
    ? {
        ...applied,
        scope: target.scope,
        serviceIds: target.serviceIds,
        collectionId: target.collectionId,
      }
    : null;
  const key = query ? JSON.stringify(query) : "";
  useEffect(() => {
    if (!query || profile) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .compare(query, ctl.signal)
      .then((d) => {
        setData(d);
        setError(null);
        setLoadedKey(key);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setData(null);
        setError(errorText(e));
        setLoadedKey(key);
      });
    return () => ctl.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, profile]);
  const run = () => {
    if (fieldError) return;
    const base = { scope: target.scope, equalDays, from: "", to: "" };
    if (mode === "previous") {
      const r = presetRange(days);
      setApplied({ ...base, ...r });
    } else if (mode === "months") {
      const b = monthRange(monthB)!;
      const a = monthRange(monthA)!;
      setApplied({
        ...base,
        from: b.from,
        to: b.to,
        baseFrom: a.from,
        baseTo: a.to,
      });
    } else {
      setApplied({
        ...base,
        from: bFrom,
        to: bTo,
        baseFrom: aFrom,
        baseTo: aTo,
      });
    }
  };

  const exportAs = async (format: "pdf" | "csv") => {
    if (!query) return;
    setExporting(format);
    setExportError(null);
    try {
      await downloadReport(format, query);
    } catch (e) {
      setExportError(errorText(e));
    } finally {
      setExporting(null);
    }
  };

  if (profile)
    return (
      <Note tone="butter">
        기간 비교는 서비스와 컬렉션에서 제공해요. 내 프로필은 기본 성과 탭에서
        직전 기간과 비교해 볼 수 있어요.
      </Note>
    );

  const loading = !!query && loadedKey !== key;
  const x = data?.compare;
  const custom = x?.mode === "CUSTOM";
  const isServices = data?.dashboard.scope === "SERVICES";

  return (
    <div className="flex flex-col gap-4">
      <section
        className={cx(card, "flex flex-col gap-3")}
        aria-label="비교 기간 선택"
      >
        <SegmentedControl<Mode>
          label="비교 방식"
          value={mode}
          onChange={setMode}
          options={[
            ["previous", "직전 같은 길이"],
            ["months", "두 달 선택"],
            ["custom", "두 기간 직접 선택"],
          ]}
        />
        {mode === "previous" && (
          <label className="flex flex-col gap-1 text-13 font-semibold">
            현재 기간
            <select
              value={days}
              onChange={(e) => setDays(Number(e.target.value))}
              className="h-ctl-md max-w-xs rounded-md border border-border px-2 font-normal"
            >
              {PRESETS.map((d) => (
                <option key={d} value={d}>
                  최근 {d}일 (직전 {d}일과 비교)
                </option>
              ))}
            </select>
          </label>
        )}
        {mode === "months" && (
          <div className="flex flex-wrap items-end gap-3 text-13">
            <label className="flex flex-col gap-1">
              기간 A(기준) 월
              <input
                type="month"
                value={monthA}
                max={thisMonth}
                onChange={(e) => setMonthA(e.target.value)}
                className="h-ctl-sm rounded-md border border-border px-2"
              />
            </label>
            <label className="flex flex-col gap-1">
              기간 B(현재) 월
              <input
                type="month"
                value={monthB}
                max={thisMonth}
                onChange={(e) => setMonthB(e.target.value)}
                className="h-ctl-sm rounded-md border border-border px-2"
              />
            </label>
          </div>
        )}
        {mode === "custom" && (
          <div className="flex flex-col gap-2 text-13">
            {(
              [
                ["기간 A(기준)", aFrom, setAFrom, aTo, setATo],
                ["기간 B(현재)", bFrom, setBFrom, bTo, setBTo],
              ] as const
            ).map(([name, f, setF, t, setT]) => (
              <div key={name} className="flex flex-wrap items-end gap-2">
                <b className="w-24">{name}</b>
                <label className="flex flex-col gap-1">
                  시작일
                  <input
                    type="date"
                    value={f}
                    max={kstToday()}
                    onChange={(e) => setF(e.target.value)}
                    className="h-ctl-sm rounded-md border border-border px-2"
                  />
                </label>
                <label className="flex flex-col gap-1">
                  종료일
                  <input
                    type="date"
                    value={t}
                    onChange={(e) => setT(e.target.value)}
                    className="h-ctl-sm rounded-md border border-border px-2"
                  />
                </label>
              </div>
            ))}
          </div>
        )}
        <div className="flex flex-wrap items-center gap-3 text-13">
          <label className="inline-flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={equalDays}
              onChange={(e) => setEqualDays(e.target.checked)}
            />
            동일 일수로 비교 (짧은 쪽 일수에 맞춰 앞에서부터 자름)
          </label>
          <Button size="sm" disabled={!!fieldError} onClick={run}>
            비교하기
          </Button>
          {fieldError && (
            <span role="alert" className="text-wine">
              {fieldError}
            </span>
          )}
        </div>
        <ul className="m-0 list-disc pl-5 text-12 text-muted">
          {COMPARE_NOTICES.map((n) => (
            <li key={n}>{n}</li>
          ))}
        </ul>
      </section>

      {error && (
        <Note role="alert" tone="wine">
          {error}
        </Note>
      )}
      {!query && (
        <p className="m-0 py-8 text-center text-13 text-muted">
          비교할 기간을 고르고 &quot;비교하기&quot;를 눌러 주세요.
        </p>
      )}
      {loading && !data && (
        <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>
      )}
      {data && x && (
        <div
          className={cx("flex flex-col gap-4", loading && "opacity-60")}
          aria-busy={loading}
        >
          <section
            className={cx(card, "flex flex-col gap-1.5")}
            aria-label="비교 기간 정보"
          >
            <h3 className={h3}>비교 기간</h3>
            <p className="m-0 text-13">
              <b>{custom ? "기간 B(현재)" : "현재 기간"}</b>{" "}
              {periodSummary(x.current)}
            </p>
            <p className="m-0 text-13">
              <b>{custom ? "기간 A(기준)" : "직전 기간"}</b>{" "}
              {periodSummary(x.base)}
            </p>
            {x.current.days !== x.base.days && (
              <p className="m-0 text-12 text-muted">
                두 기간의 길이가 달라요({x.current.days}일 vs {x.base.days}일).
                총량보다 일평균을 함께 보세요. 필요하면 &quot;동일 일수로
                비교&quot;를 켤 수 있어요.
              </p>
            )}
            {x.overlapping && (
              <Note tone="butter">
                두 기간이 겹쳐요. 겹친 날짜는 양쪽에 모두 포함돼요.
              </Note>
            )}
          </section>

          {data.rows.length === 0 ? (
            <Note>비교할 서비스가 없어요.</Note>
          ) : (
            <section className={card} aria-label="기간 비교 지표">
              <h3 className={h3}>지표 비교</h3>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[640px] border-collapse text-13">
                  <thead>
                    <tr className="text-left text-muted">
                      <th className="py-1.5 pr-3">지표</th>
                      <th className="py-1.5 pr-3 text-right">
                        {custom ? "기간 B" : "현재"}
                      </th>
                      <th className="py-1.5 pr-3 text-right">
                        {custom ? "기간 A" : "직전"}
                      </th>
                      <th className="py-1.5 pr-3 text-right">변화</th>
                      <th className="py-1.5 pr-3 text-right">
                        일평균(현재 / 비교)
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.rows.map((r) => (
                      <tr key={r.name} className="border-t border-border">
                        <td className="py-1.5 pr-3" title={r.definition}>
                          {r.name}
                          {r.basis && (
                            <span className="ml-1.5 text-12 text-muted">
                              ({r.basis})
                            </span>
                          )}
                        </td>
                        <td className="py-1.5 pr-3 text-right tabular-nums">
                          {compareCellText(r.cur, r.curKind, isRateRow(r.name))}
                        </td>
                        <td className="py-1.5 pr-3 text-right tabular-nums">
                          {compareCellText(
                            r.prev,
                            r.prevKind,
                            isRateRow(r.name),
                          )}
                        </td>
                        <td className="py-1.5 pr-3 text-right tabular-nums">
                          {compareChangeText(r)}
                        </td>
                        <td className="py-1.5 pr-3 text-right tabular-nums text-muted">
                          {avgText(r.curAvg)} / {avgText(r.prevAvg)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <p className="m-0 mt-2 text-12 text-muted">
                지표 이름에 마우스를 올리면 정의가 보여요. 비율은 %p 차이로
                비교하고, 기준값이 0이거나 값이 없으면 변화율을 계산하지 않아요.
              </p>
            </section>
          )}

          {isServices && data.dashboard.current && data.dashboard.previous && (
            <section className={card} aria-label="유입 분류 비교">
              <h3 className={h3}>유입 분류 비교 (동의 기반 상세 방문)</h3>
              <SourceGroupTable data={data} custom={custom} />
              <p className="m-0 mt-2 text-12 text-muted">
                Referrer와 허용된 파라미터로 확인된 출처만 일반 검색·AI
                검색·SNS로 분류해요. 확인할 수 없는 유입은 직접 방문 또는 출처
                미확인이고 AI 검색으로 추정하지 않아요. Google 검색 결과의 AI
                요약 유입은 일반 검색과 구분되지 않아요. 분류별 방문자는 분류
                안에서 중복을 제거한 값이라 분류 사이에 더할 수 없어요.
              </p>
            </section>
          )}

          <section className={card} aria-label="월별 전체 성과 추이">
            <h3 className={h3}>월별 전체 성과 추이</h3>
            {x.monthly.length === 0 ? (
              <p className="m-0 text-13 text-muted">표시할 데이터가 없어요.</p>
            ) : (
              <>
                <MonthlyTrendChart
                  points={x.monthly}
                  seriesKeys={
                    isServices
                      ? ["views", "launches"]
                      : ["serviceClicks", "newLikes"]
                  }
                  labels={
                    isServices
                      ? ["상세 조회", "이용하기 클릭"]
                      : ["포함 서비스 상세 이동", "신규 좋아요"]
                  }
                  label="월별 성과 추이"
                />
                <Legend
                  items={
                    isServices
                      ? [
                          ["#35445c", "상세 조회(공식)"],
                          ["#823f43", "이용하기 클릭 수(공식)"],
                        ]
                      : [
                          ["#35445c", "포함 서비스 상세 이동"],
                          ["#823f43", "신규 좋아요"],
                        ]
                  }
                />
                <div className="mt-2 overflow-x-auto">
                  <table className="w-full min-w-[520px] border-collapse text-12">
                    <thead>
                      <tr className="text-left text-muted">
                        <th className="py-1 pr-3">월</th>
                        {isServices ? (
                          <>
                            <th className="py-1 pr-3 text-right">조회</th>
                            <th className="py-1 pr-3 text-right">
                              이용하기 클릭
                            </th>
                            <th className="py-1 pr-3 text-right">신규 반응</th>
                            <th className="py-1 pr-3 text-right">
                              순방문자(월 전체 중복 제거)
                            </th>
                          </>
                        ) : (
                          <>
                            <th className="py-1 pr-3 text-right">상세 이동</th>
                            <th className="py-1 pr-3 text-right">
                              신규 좋아요
                            </th>
                            <th className="py-1 pr-3 text-right">
                              상세 조회(동의 기반)
                            </th>
                          </>
                        )}
                      </tr>
                    </thead>
                    <tbody>
                      {x.monthly.map((m) => (
                        <tr key={m.month} className="border-t border-border">
                          <td className="py-1 pr-3">
                            {m.month}
                            {m.inProgress && (
                              <span className="ml-1 text-muted">
                                (진행 중, 오늘까지)
                              </span>
                            )}
                          </td>
                          {(isServices
                            ? ["views", "launches", "reactions", "visitors"]
                            : ["serviceClicks", "newLikes", "detailViews"]
                          ).map((k) => (
                            <td
                              key={k}
                              className="py-1 pr-3 text-right tabular-nums"
                            >
                              {trendValueText(m.values[k])}
                            </td>
                          ))}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <p className="m-0 mt-2 text-12 text-muted">
                  값이 없는 달(미수집·보관 범위 밖)은 0건이 아니며 그래프에서
                  선을 이어 그리지 않아요. 속이 빈 점은 진행 중인 달이에요.
                </p>
              </>
            )}
          </section>

          <section className={card} aria-label="성과 인사이트">
            <h3 className={h3}>성과 인사이트 (규칙 기반)</h3>
            <p className="m-0 mb-3 text-12 text-muted">
              관측 사실과 점검 제안을 나눠 보여 줘요. 원인이나 인과관계를
              단정하지 않으며 표본이 {x.insights.thresholds.minSample}건
              미만이면 제공하지 않아요. 외부 AI 서비스를 쓰지 않고 규칙으로만
              계산해요.
            </p>
            {x.insights.items.length === 0 ? (
              <p className="m-0 text-13 text-muted">
                표본과 변화 기준을 충족한 인사이트가 없어요.
              </p>
            ) : (
              <ul className="m-0 flex list-none flex-col gap-3 p-0">
                {x.insights.items.map((i, idx) => (
                  <li
                    key={`${i.rule}-${idx}`}
                    className="rounded-md border border-border p-3 text-13"
                  >
                    <b>{i.title}</b>
                    <p className="m-0 mt-1">
                      <span className="mr-1.5 rounded-pill bg-navy-50 px-2 py-0.5 text-12 font-semibold text-navy">
                        관측 사실
                      </span>
                      {i.observation}
                    </p>
                    {i.suggestion && (
                      <p className="m-0 mt-1">
                        <span className="mr-1.5 rounded-pill bg-butter-50 px-2 py-0.5 text-12 font-semibold text-butter-ink">
                          점검 제안
                        </span>
                        {i.suggestion}
                      </p>
                    )}
                    <p className="m-0 mt-1 text-12 text-muted">
                      근거: {i.basis}
                    </p>
                  </li>
                ))}
              </ul>
            )}
            {x.insights.limited.length > 0 && (
              <details className="mt-3 text-13">
                <summary className="cursor-pointer text-muted">
                  제공하지 않은 인사이트 {x.insights.limited.length}건 (표본
                  부족·미수집 등)
                </summary>
                <ul className="m-0 mt-2 list-disc pl-5 text-12 text-muted">
                  {x.insights.limited.map((l, idx) => (
                    <li key={`${l.rule}-${idx}`}>
                      {l.title}: {LIMITED_REASON[l.reason] ?? "비교 불가"}
                      {l.need !== null &&
                        ` (${fmtCount(l.have ?? 0)} / 필요 ${fmtCount(l.need)})`}
                    </li>
                  ))}
                </ul>
              </details>
            )}
          </section>

          <section className={card} aria-label="비교 리포트 내려받기">
            <h3 className={h3}>이 조건으로 리포트 내려받기</h3>
            <p className="m-0 mb-3 text-13 text-muted">
              화면과 같은 두 기간·동일 일수 조건으로 PDF·CSV를 바로 만들어
              드려요. 파일은 서버에 보관하지 않아요.
            </p>
            <div className="flex flex-wrap gap-2">
              <Button
                variant="ghost"
                disabled={exporting !== null}
                onClick={() => exportAs("pdf")}
              >
                {exporting === "pdf" ? "PDF 만드는 중…" : "PDF 리포트"}
              </Button>
              <Button
                variant="ghost"
                disabled={exporting !== null}
                onClick={() => exportAs("csv")}
              >
                {exporting === "csv" ? "CSV 만드는 중…" : "CSV 내려받기"}
              </Button>
            </div>
            {exportError && (
              <Note role="alert" tone="wine" className="mt-3">
                {exportError}
              </Note>
            )}
          </section>
        </div>
      )}
    </div>
  );
}

function SourceGroupTable({
  data,
  custom,
}: {
  data: Comparison;
  custom: boolean;
}) {
  const cur = data.dashboard.current!.sources;
  const prev = data.dashboard.previous!.sources;
  const cell = (
    src: typeof cur,
    cat: string,
  ): { events: string; visitors: string } => {
    if (src.status === "NOT_COLLECTED")
      return { events: "미수집", visitors: "미수집" };
    const g = src.groups.find((x) => x.category === cat);
    return {
      events: fmtCount(g?.events ?? 0),
      visitors: fmtCount(g?.visitors ?? 0),
    };
  };
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[520px] border-collapse text-13">
        <thead>
          <tr className="text-left text-muted">
            <th className="py-1.5 pr-3">유입 분류</th>
            <th className="py-1.5 pr-3 text-right">
              {custom ? "기간 B" : "현재"} 방문 / 방문자
            </th>
            <th className="py-1.5 pr-3 text-right">
              {custom ? "기간 A" : "직전"} 방문 / 방문자
            </th>
          </tr>
        </thead>
        <tbody>
          {CATEGORY_ORDER.map((cat) => {
            const a = cell(cur, cat);
            const b = cell(prev, cat);
            return (
              <tr key={cat} className="border-t border-border">
                <td className="py-1.5 pr-3">{SOURCE_CATEGORY_LABEL[cat]}</td>
                <td className="py-1.5 pr-3 text-right tabular-nums">
                  {a.events} / {a.visitors}
                </td>
                <td className="py-1.5 pr-3 text-right tabular-nums">
                  {b.events} / {b.visitors}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
