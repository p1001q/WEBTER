"use client";

import { useMemo } from "react";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import {
  BASIC_NOTICES,
  PROFILE_NOTICES,
  METRIC_HELP,
  PATH_LABEL,
  SOURCE_LABEL,
  STATUS_LABEL,
  VERSION_METRIC_LABEL,
  VERSION_REASON,
  VERSION_WINDOWS,
  changeText,
  dayValueText,
  figureText,
  fmtCount,
  pathShares,
  rateBasis,
  rateText,
  type Dashboard,
  type Figure,
  type Rate,
  type Status,
  type VersionCompare,
} from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";
import {
  CHART_COLORS,
  ColumnBars,
  DailyLineChart,
  HBars,
  Legend,
} from "./CreatorCharts";

export const card = "rounded-lg border border-border bg-card p-4";
export const h3 = "m-0 mb-3 text-16 font-bold";

export const stamp = (iso: string | null) =>
  iso
    ? new Date(iso).toLocaleString("ko-KR", {
        timeZone: "Asia/Seoul",
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
      }) + " (KST)"
    : "집계 기록 없음";

export function StatusBadge({ status }: { status: Status }) {
  const tone =
    status === "READY"
      ? "bg-navy-50 text-navy"
      : status === "NOT_COLLECTED" || status === "UNAVAILABLE"
        ? "bg-wine-50 text-wine"
        : "bg-butter-50 text-butter-ink";
  return (
    <span
      className={cx("rounded-pill px-2 py-0.5 text-12 font-semibold", tone)}
    >
      {STATUS_LABEL[status]}
    </span>
  );
}

export function Overview({ data }: { data: Dashboard }) {
  const prev = data.previousPeriod;
  const cov =
    data.current?.metrics.coverage ??
    data.collection?.coverage ??
    data.profile?.current.coverage;
  return (
    <section className={cx(card, "flex flex-col gap-2")} aria-label="분석 범위">
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-13">
        <b>
          {data.period.from} ~ {data.period.to} ({data.period.days}일)
        </b>
        <span className="text-muted">
          비교: 직전 같은 길이 {prev.from} ~ {prev.to}
        </span>
        <span className="text-muted">한국 시간(KST) 기준</span>
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-13 text-muted">
        <span>마지막 집계 {stamp(data.lastAggregatedAt)}</span>
        <span>화면 생성 {stamp(data.generatedAt)}</span>
        {cov && (
          <span className="inline-flex items-center gap-2">
            동의 기반 상세 분석 수집 범위 <StatusBadge status={cov.status} />
            <span>
              {cov.days}일 중 집계 완료 {cov.readyDays}일 · 집계 중{" "}
              {cov.aggregatingDays}일 · 미수집 {cov.notCollectedDays}일
            </span>
          </span>
        )}
      </div>
      <ul className="m-0 list-disc pl-5 text-12 text-muted">
        {(data.scope === "PROFILE" ? PROFILE_NOTICES : BASIC_NOTICES).map(
          (n) => (
            <li key={n}>{n}</li>
          ),
        )}
      </ul>
    </section>
  );
}

export function Kpi({
  label,
  value,
  prev,
  change,
  note,
  sub,
}: {
  label: string;
  value: string;
  prev?: string;
  change?: string;
  note?: string | null;
  sub?: string;
}) {
  return (
    <div className="rounded-md border border-border bg-card p-3">
      <div className="text-12 text-muted">{label}</div>
      <div className="mt-0.5 text-24 font-extrabold tabular-nums">{value}</div>
      {sub && <div className="text-12 text-muted">{sub}</div>}
      {prev !== undefined && (
        <div className="mt-1 text-12 text-text-2">
          직전 {prev}
          {change && change !== "-" ? ` · ${change}` : ""}
        </div>
      )}
      {note && <div className="mt-0.5 text-12 text-butter-ink">{note}</div>}
    </div>
  );
}

export const figNote = (f: Figure | undefined | null): string | null =>
  f && f.value !== null && f.status !== "READY" ? STATUS_LABEL[f.status] : null;
export const rateNote = (r: Rate | undefined | null): string | null =>
  r && r.numerator !== null && r.status !== "READY"
    ? STATUS_LABEL[r.status]
    : null;

export function ServicesBody({
  data,
  versions,
  versionError,
  versionWindow,
  onWindow,
  versionService,
  onVersionService,
}: {
  data: Dashboard;
  versions: VersionCompare[] | null;
  versionError: string | null;
  versionWindow: number;
  onWindow: (w: number) => void;
  versionService: number | null;
  onVersionService: (id: number) => void;
}) {
  const cur = data.current!;
  const prev = data.previous!;
  const series = data.series!;
  const d = cur.metrics.detail;
  const pd = prev.metrics.detail;
  const shares = pathShares(d.firstValidLaunchPairsByPath);
  const dow = ["월", "화", "수", "목", "금", "토", "일"];
  const multi = data.targets.length > 1;
  const reactions: [string, keyof typeof cur.reactions][] = [
    ["좋아요", "recommend"],
    ["아쉬워요", "notRecommend"],
    ["저장", "save"],
    ["리뷰", "review"],
  ];
  return (
    <>
      <section className={card} aria-label="핵심 지표">
        <h3 className={h3}>
          {multi
            ? `통합 성과 (서비스 ${data.targets.length}개)`
            : data.targets[0]?.name}
        </h3>
        {multi && (
          <p className="m-0 mb-3 text-12 text-muted">
            조회·클릭·반응처럼 더할 수 있는 지표만 합산했고, 순방문자와 전환율은
            선택한 서비스 전체를 기준으로 다시 계산했어요. 컬렉션을 거쳐 들어온
            방문은 유입 경로로만 보이며 합계에 다시 더하지 않아요.
          </p>
        )}
        <div className="grid grid-cols-[repeat(auto-fill,minmax(180px,1fr))] gap-3">
          <Kpi
            label="상세 조회(공식)"
            value={fmtCount(cur.metrics.official.views)}
            prev={fmtCount(prev.metrics.official.views)}
            change={changeText(
              cur.metrics.official.views,
              prev.metrics.official.views,
            )}
          />
          <Kpi
            label="이용하기 클릭 수(공식)"
            value={fmtCount(cur.metrics.official.launches)}
            prev={fmtCount(prev.metrics.official.launches)}
            change={changeText(
              cur.metrics.official.launches,
              prev.metrics.official.launches,
            )}
            sub="외부 서비스 접속·가입 성공 아님"
          />
          <Kpi
            label="순방문자(동의 기반)"
            value={figureText(cur.visitors.total)}
            prev={figureText(prev.visitors.total)}
            change={changeText(
              cur.visitors.total.value,
              prev.visitors.total.value,
            )}
            note={figNote(cur.visitors.total)}
          />
          <Kpi
            label="신규 방문자"
            value={figureText(cur.visitors.newVisitors)}
            prev={figureText(prev.visitors.newVisitors)}
            change={changeText(
              cur.visitors.newVisitors.value,
              prev.visitors.newVisitors.value,
            )}
          />
          <Kpi
            label="재방문자"
            value={figureText(cur.visitors.returningVisitors)}
            prev={figureText(prev.visitors.returningVisitors)}
            change={changeText(
              cur.visitors.returningVisitors.value,
              prev.visitors.returningVisitors.value,
            )}
          />
          <Kpi
            label="카드 노출(동의 기반)"
            value={figureText(cur.impressions.impressionEvents)}
            prev={figureText(prev.impressions.impressionEvents)}
            change={changeText(
              cur.impressions.impressionEvents.value,
              prev.impressions.impressionEvents.value,
            )}
          />
          <Kpi
            label="카드 노출 → 상세 이동률"
            value={rateText(cur.impressions.detailTransition)}
            sub={rateBasis(cur.impressions.detailTransition)}
            prev={rateText(prev.impressions.detailTransition)}
            note={rateNote(cur.impressions.detailTransition)}
          />
          <Kpi
            label="상세 방문 후 이용하기 전환율"
            value={rateText(d.viaDetailConversion)}
            sub={rateBasis(d.viaDetailConversion)}
            prev={rateText(pd.viaDetailConversion)}
            note={rateNote(d.viaDetailConversion)}
          />
          <Kpi
            label="카드 직접 이용 전환율"
            value={rateText(d.cardDirectConversion)}
            sub={rateBasis(d.cardDirectConversion)}
            prev={rateText(pd.cardDirectConversion)}
            note={rateNote(d.cardDirectConversion)}
          />
          <Kpi
            label="분석 포괄 비율"
            value={rateText(d.launchObservedShare)}
            sub={rateBasis(d.launchObservedShare)}
            prev={rateText(pd.launchObservedShare)}
          />
        </div>
        <div className="mt-3 grid grid-cols-[repeat(auto-fill,minmax(180px,1fr))] gap-3">
          {reactions.map(([label, k]) => (
            <Kpi
              key={k}
              label={`신규 ${label}`}
              value={fmtCount(cur.reactions[k].added)}
              sub={`취소 ${fmtCount(cur.reactions[k].cancelled)}`}
              prev={fmtCount(prev.reactions[k].added)}
              change={changeText(
                cur.reactions[k].added,
                prev.reactions[k].added,
              )}
            />
          ))}
        </div>
      </section>

      <section className={card} aria-label="일별 추이">
        <h3 className={h3}>일별 추이</h3>
        <DailyLineChart rows={series.daily} markers={data.versionMarkers} />
        <Legend
          items={[
            [CHART_COLORS.views, "상세 조회(공식)"],
            [CHART_COLORS.launches, "이용하기 클릭 수(공식)"],
          ]}
        />
        {data.versionMarkers.length > 0 && (
          <p className="m-0 mt-2 text-12 text-muted">
            세로 점선은 WEBTER에 기록된 버전 변경 시점이에요. 외부 서비스의 실제
            배포 시각이 아니고, 이후 변화가 변경 때문이라고 단정할 수 없어요.
          </p>
        )}
        <p className="m-0 mt-2 text-12 text-muted">
          그래프 아래 옅은 막대는 동의 기반 상세 분석이 집계된 날이에요. 막대가
          없는 날은 상세 지표가 미수집이며 0이 아니에요.
        </p>
        <details className="mt-2 text-13">
          <summary className="cursor-pointer text-muted">일별 표 보기</summary>
          <div className="mt-2 overflow-x-auto">
            <table className="w-full min-w-[560px] border-collapse text-right text-12">
              <thead>
                <tr className="text-muted">
                  <th className="p-1.5 text-left">날짜</th>
                  <th className="p-1.5">조회</th>
                  <th className="p-1.5">이용하기 클릭 수</th>
                  <th className="p-1.5">상세 방문(동의)</th>
                  <th className="p-1.5">그날 방문자(동의)</th>
                  <th className="p-1.5 text-left">상태</th>
                </tr>
              </thead>
              <tbody>
                {series.daily.map((r) => (
                  <tr key={r.day} className="border-t border-border">
                    <td className="p-1.5 text-left">{r.day}</td>
                    <td className="p-1.5">{fmtCount(r.views)}</td>
                    <td className="p-1.5">{fmtCount(r.launches)}</td>
                    <td className="p-1.5">
                      {r.detailVisits === null
                        ? "미수집"
                        : fmtCount(r.detailVisits)}
                    </td>
                    <td className="p-1.5">
                      {r.detailVisitors === null
                        ? "미수집"
                        : fmtCount(r.detailVisitors)}
                    </td>
                    <td className="p-1.5 text-left">
                      {STATUS_LABEL[r.detailStatus]}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </details>
      </section>

      <div className="grid gap-4 md:grid-cols-2">
        <section className={card} aria-label="유입 경로">
          <h3 className={h3}>유입 경로 (동의 기반)</h3>
          {cur.sources.rows.length === 0 ? (
            <p className="m-0 text-13 text-muted">
              {STATUS_LABEL[cur.sources.status]} — 기록이 없어 표시하지 않아요.
              0건이 아니에요.
            </p>
          ) : (
            <>
              <HBars
                rows={cur.sources.rows.slice(0, 10).map((s) => ({
                  label: SOURCE_LABEL[s.source] ?? s.source,
                  value: s.events,
                  note: `방문자 ${fmtCount(s.visitors)}`,
                }))}
              />
              <p className="m-0 mt-2 text-12 text-muted">
                경로별 방문자는 경로 안에서 중복을 제거한 값이라 경로 사이에
                더할 수 없어요. 컬렉션 경유는 이 목록에만 보이며 위 합계에 다시
                더하지 않아요.
              </p>
            </>
          )}
        </section>
        <section className={card} aria-label="이용 경로">
          <h3 className={h3}>카드 직접 이용 vs 상세 경유</h3>
          {shares === null ? (
            <p className="m-0 text-13 text-muted">
              {STATUS_LABEL[cur.metrics.coverage.status]} — 수집 기록이 없어
              표시하지 않아요.
            </p>
          ) : shares.every((s) => s.count === 0) ? (
            <p className="m-0 text-13 text-muted">
              기간 안에 분석 세션과 연결된 이용하기 클릭이 없어요(실제 0건).
            </p>
          ) : (
            <>
              <HBars
                rows={shares.map((s) => ({
                  label: PATH_LABEL[s.key],
                  value: s.count,
                  note: `${Math.round(s.share * 1000) / 10}%`,
                  color:
                    s.key === "UNKNOWN" || s.key === "OTHER"
                      ? "#9a968c"
                      : undefined,
                }))}
              />
              <p className="m-0 mt-2 text-12 text-muted">
                같은 서비스·세션의 첫 유효 이용하기 클릭 기준이에요. 비중의
                분모는 네 경로의 합이고, 위 전환율의 분모(카드 노출·상세 방문)와
                달라요. 공식 이용하기 클릭 수와도 다른 값이에요. 기타·미확인은
                두 유형에 넣지 않아요.
              </p>
            </>
          )}
        </section>
      </div>

      <section className={card} aria-label="요일별 시간대별">
        <h3 className={h3}>요일별 · 시간대별 (공식 조회+이용하기 클릭)</h3>
        <ColumnBars
          label="요일별"
          labels={dow}
          values={series.distribution.weekday.map((b) => b.views + b.launches)}
        />
        <div className="h-3" />
        <ColumnBars
          label="시간대별"
          labels={series.distribution.hourly.map((b) =>
            b.key % 3 === 0 ? String(b.key) : "",
          )}
          values={series.distribution.hourly.map((b) => b.views + b.launches)}
        />
        {series.distribution.hourlyPartial && (
          <p className="m-0 mt-2 text-12 text-muted">
            원본이 파기된 기간이 있어 시간대별 합이 전체보다 작을 수 있어요.
          </p>
        )}
      </section>

      {multi && (
        <section className={card} aria-label="서비스별 비교">
          <h3 className={h3}>서비스별 비교</h3>
          <div className="overflow-x-auto">
            <table className="w-full min-w-[480px] border-collapse text-right text-13">
              <thead>
                <tr className="text-12 text-muted">
                  <th className="p-1.5 text-left">서비스</th>
                  <th className="p-1.5">조회</th>
                  <th className="p-1.5">이용하기 클릭 수</th>
                  <th className="p-1.5">신규 반응</th>
                  <th className="p-1.5">상세 방문(동의)</th>
                </tr>
              </thead>
              <tbody>
                {data.perService.map((r, i) => (
                  <tr key={r.serviceId} className="border-t border-border">
                    <td className="p-1.5 text-left">
                      {i + 1}. {r.name}
                    </td>
                    <td className="p-1.5">{fmtCount(r.views)}</td>
                    <td className="p-1.5">{fmtCount(r.launches)}</td>
                    <td className="p-1.5">{fmtCount(r.reactionsAdded)}</td>
                    <td className="p-1.5">
                      {r.detailVisits === null
                        ? "미수집"
                        : fmtCount(r.detailVisits)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="m-0 mt-2 text-12 text-muted">
            순위는 조회 수 기준이에요. 순방문자·전환율은 서비스별로 더하거나
            평균내지 않아 표에 넣지 않았어요.
          </p>
        </section>
      )}

      <VersionSection
        data={data}
        versions={versions}
        error={versionError}
        win={versionWindow}
        onWindow={onWindow}
        serviceId={versionService}
        onService={onVersionService}
      />
    </>
  );
}

export function VersionSection({
  data,
  versions,
  error,
  win,
  onWindow,
  serviceId,
  onService,
}: {
  data: Dashboard;
  versions: VersionCompare[] | null;
  error: string | null;
  win: number;
  onWindow: (w: number) => void;
  serviceId: number | null;
  onService: (id: number) => void;
}) {
  return (
    <section className={card} aria-label="버전별 변화">
      <h3 className={h3}>버전 기록 전후 변화</h3>
      <div className="mb-3 flex flex-wrap items-center gap-3 text-13">
        {data.targets.length > 1 && (
          <label className="flex items-center gap-2">
            서비스
            <select
              value={serviceId ?? ""}
              onChange={(e) => onService(Number(e.target.value))}
              className="h-ctl-sm rounded-md border border-border px-2"
            >
              {data.targets.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </label>
        )}
        <SegmentedControl<string>
          label="전후 비교 기간"
          value={String(win)}
          onChange={(v) => onWindow(Number(v))}
          options={VERSION_WINDOWS.map(
            (w) => [String(w), `전후 ${w}일`] as const,
          )}
        />
      </div>
      <Note className="mb-3">
        WEBTER에 기록된 버전 기록 시점을 기준으로, 변경 당일을 뺀 앞뒤 같은
        길이의 공식 지표를 비교해요. 외부 서비스의 실제 배포 시각이 아니며,
        변화가 변경 때문이라고 단정할 수 없어요(같은 기간의 다른 요인이 영향을
        줄 수 있어요).
      </Note>
      {error ? (
        <Note role="alert" tone="wine">
          {error}
        </Note>
      ) : versions === null ? (
        <p className="m-0 text-13 text-muted">불러오는 중…</p>
      ) : versions.length === 0 ? (
        <p className="m-0 text-13 text-muted">
          이 서비스에는 아직 기록된 버전이 없어요.
        </p>
      ) : (
        <ul className="m-0 flex list-none flex-col gap-3 p-0">
          {versions.map((v) => (
            <li
              key={v.versionId}
              className="rounded-md border border-border p-3"
            >
              <div className="flex flex-wrap items-baseline gap-2 text-14">
                <b>{v.version}</b>
                <span className="text-text-2">{v.title}</span>
                <span className="text-12 text-muted">
                  기록 시점 {v.changeDate}
                  {v.otherVersionsInWindows > 0 &&
                    ` · 비교 기간에 다른 버전 기록 ${v.otherVersionsInWindows}건 포함`}
                </span>
              </div>
              {!v.comparable ? (
                <p className="m-0 mt-1 text-13 text-muted">
                  {VERSION_REASON[v.reason ?? ""] ?? "비교할 수 없어요."}
                </p>
              ) : (
                <div className="mt-2 overflow-x-auto">
                  <table className="w-full min-w-[420px] border-collapse text-right text-13">
                    <thead>
                      <tr className="text-12 text-muted">
                        <th className="p-1 text-left">지표</th>
                        <th className="p-1">
                          이전 {v.windowDays}일
                          <br />
                          {v.before?.from.slice(5)}~{v.before?.to.slice(5)}
                        </th>
                        <th className="p-1">
                          이후 {v.windowDays}일
                          <br />
                          {v.after?.from.slice(5)}~{v.after?.to.slice(5)}
                        </th>
                        <th className="p-1">차이</th>
                        <th className="p-1">변화율</th>
                      </tr>
                    </thead>
                    <tbody>
                      {Object.entries(v.changes).map(([k, c]) => (
                        <tr key={k} className="border-t border-border">
                          <td className="p-1 text-left">
                            {VERSION_METRIC_LABEL[k] ?? k}
                          </td>
                          <td className="p-1">{fmtCount(c.before)}</td>
                          <td className="p-1">{fmtCount(c.after)}</td>
                          <td className="p-1">
                            {c.diff > 0 ? "+" : ""}
                            {fmtCount(c.diff)}
                          </td>
                          <td className="p-1">
                            {c.pct === null
                              ? "기준값 0"
                              : `${c.pct > 0 ? "+" : ""}${Math.round(c.pct * 1000) / 10}%`}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export function ProfileBody({ data }: { data: Dashboard }) {
  const p = data.profile!;
  const cur = p.current;
  const prev = p.previous;
  const sources = cur.sources;
  return (
    <>
      <section className={card} aria-label="프로필 방문 성과">
        <h3 className={h3}>내 프로필 방문(동의 기반)</h3>
        <div className="grid grid-cols-[repeat(auto-fill,minmax(180px,1fr))] gap-3">
          <Kpi
            label="프로필 조회"
            value={figureText(cur.views)}
            prev={figureText(prev.views)}
            change={changeText(cur.views.value, prev.views.value)}
            note={figNote(cur.views)}
          />
          <Kpi
            label="프로필 순방문자"
            value={figureText(cur.visitors)}
            prev={figureText(prev.visitors)}
            change={changeText(cur.visitors.value, prev.visitors.value)}
            note={figNote(cur.visitors)}
            sub="기간 전체 중복 제거"
          />
        </div>
        {cur.views.value === null && (
          <p className="m-0 mt-3 text-12 text-butter-ink">
            {STATUS_LABEL[cur.views.status]}: 이 기간에는 분석 수집 기록이 없어
            0건으로 보지 않아요.
          </p>
        )}
      </section>
      <section className={card} aria-label="일별 프로필 조회">
        <h3 className={h3}>일별 프로필 조회</h3>
        <ColumnBars
          label="일별 프로필 조회"
          labels={p.daily.map((d, i) =>
            i % Math.max(1, Math.ceil(p.daily.length / 8)) === 0
              ? d.day.slice(5)
              : "",
          )}
          values={p.daily.map((d) => d.views ?? 0)}
        />
        {p.daily.some((d) => d.views === null) && (
          <p className="m-0 mt-2 text-12 text-muted">
            수집하지 않은 날은 그래프에 0으로 그려지지만 실제 0건이 아니에요.
            아래 표에서 날짜별 상태를 확인할 수 있어요.
          </p>
        )}
        <details className="mt-3 text-13">
          <summary className="cursor-pointer font-semibold">
            날짜별 값 보기
          </summary>
          <table className="mt-2 w-full border-collapse text-right text-13">
            <thead>
              <tr className="text-12 text-muted">
                <th className="p-1.5 text-left">날짜</th>
                <th className="p-1.5">조회</th>
                <th className="p-1.5">그날 순방문자</th>
              </tr>
            </thead>
            <tbody>
              {p.daily.map((d) => (
                <tr key={d.day} className="border-t border-border">
                  <td className="p-1.5 text-left">{d.day}</td>
                  <td className="p-1.5">{dayValueText(d.views, d.status)}</td>
                  <td className="p-1.5">
                    {dayValueText(d.visitors, d.status)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      </section>
      <section className={card} aria-label="프로필 유입 경로">
        <h3 className={h3}>유입 경로(프로필 조회)</h3>
        {sources.rows.length === 0 ? (
          <p className="m-0 text-13 text-muted">
            {sources.status === "READY"
              ? "기간 안에 프로필 조회가 없어요(실제 0건)."
              : `${STATUS_LABEL[sources.status]} — 표시할 기록이 없어요.`}
          </p>
        ) : (
          <>
            <HBars
              rows={sources.rows.slice(0, 8).map((s) => ({
                label: SOURCE_LABEL[s.source] ?? s.source,
                value: s.events,
                note: `방문자 ${fmtCount(s.visitors)}`,
              }))}
            />
            <p className="m-0 mt-2 text-12 text-muted">
              경로별 방문자는 경로 안에서 중복을 제거한 값이라 경로 간 합이 전체
              순방문자와 다를 수 있어요.
            </p>
          </>
        )}
      </section>
    </>
  );
}

export function CollectionBody({ data }: { data: Dashboard }) {
  const c = data.collection!;
  const series = c.dailyClicks;
  return (
    <>
      <section className={card} aria-label="컬렉션 기본 성과">
        <h3 className={h3}>{c.title}</h3>
        <div className="grid grid-cols-[repeat(auto-fill,minmax(180px,1fr))] gap-3">
          <Kpi label="좋아요(현재 유지 중)" value={fmtCount(c.likesTotal)} />
          <Kpi
            label="기간 내 신규 좋아요"
            value={fmtCount(c.newLikes)}
            prev={fmtCount(c.previousNewLikes)}
            change={changeText(c.newLikes, c.previousNewLikes)}
            sub="지금도 유지 중인 좋아요만"
          />
          <Kpi
            label="포함 서비스 상세 이동"
            value={fmtCount(c.serviceClicks)}
            prev={fmtCount(c.previousServiceClicks)}
            change={changeText(c.serviceClicks, c.previousServiceClicks)}
            note={
              c.clickStatus === "READY"
                ? null
                : "원본은 90일만 보관해 일부만 집계"
            }
          />
          <Kpi
            label="컬렉션 상세 조회(동의 기반)"
            value={
              c.detailViews === null
                ? STATUS_LABEL[c.viewsStatus]
                : fmtCount(c.detailViews)
            }
            note={
              c.viewsStatus === "READY" ? null : STATUS_LABEL[c.viewsStatus]
            }
          />
          <Kpi
            label="컬렉션 방문자(동의 기반)"
            value={
              c.detailVisitors === null
                ? c.detailVisitorsReason === "RAW_EXPIRED"
                  ? "계산 불가"
                  : "미수집"
                : fmtCount(c.detailVisitors)
            }
          />
          <Kpi
            label="컬렉션 저장"
            value="준비 중"
            sub="저장 기능 연동 후 제공"
          />
        </div>
        <p className="m-0 mt-3 text-12 text-muted">
          컬렉션 분석은 이 컬렉션 자체 성과와 이 컬렉션을 거쳐 포함 서비스
          상세로 이동한 횟수만 보여 줘요. 타인 서비스가 포함돼 있어도 그
          서비스의 전체 통계는 볼 수 없어요. 컬렉션을 거친 이동은 서비스 성과
          합계에 더하지 않아요.
        </p>
      </section>
      <section className={card} aria-label="일별 이동">
        <h3 className={h3}>일별 포함 서비스 상세 이동</h3>
        <ColumnBars
          label="일별 포함 서비스 상세 이동"
          labels={series.map((s, i) =>
            i % Math.max(1, Math.ceil(series.length / 8)) === 0
              ? s.day.slice(5)
              : "",
          )}
          values={series.map((s) => s.clicks)}
        />
      </section>
      <section className={card} aria-label="포함 서비스별 경유 이동">
        <h3 className={h3}>포함 서비스별 이 컬렉션 경유 이동</h3>
        {c.items.length === 0 ? (
          <p className="m-0 text-13 text-muted">표시할 포함 서비스가 없어요.</p>
        ) : (
          <table className="w-full border-collapse text-right text-13">
            <thead>
              <tr className="text-12 text-muted">
                <th className="p-1.5 text-left">서비스</th>
                <th className="p-1.5">현재 기간</th>
                <th className="p-1.5">직전 기간</th>
                <th className="p-1.5">변화율</th>
              </tr>
            </thead>
            <tbody>
              {c.items.map((i) => (
                <tr key={i.serviceId} className="border-t border-border">
                  <td className="p-1.5 text-left">
                    {i.name}
                    {!i.mine && (
                      <span className="ml-1.5 text-12 text-muted">
                        타인 서비스
                      </span>
                    )}
                  </td>
                  <td className="p-1.5">{fmtCount(i.viaClicks)}</td>
                  <td className="p-1.5">{fmtCount(i.previousViaClicks)}</td>
                  <td className="p-1.5">
                    {changeText(i.viaClicks, i.previousViaClicks)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </>
  );
}

export function MetricHelp() {
  const rows = useMemo(() => METRIC_HELP, []);
  return (
    <section className={card} aria-label="지표 정의">
      <h3 className={h3}>지표 정의</h3>
      <div className="flex flex-col gap-2">
        {rows.map((m) => (
          <details
            key={m.name}
            className="rounded-md border border-border px-3 py-2 text-13"
          >
            <summary className="cursor-pointer font-semibold">{m.name}</summary>
            <dl className="m-0 mt-2 grid grid-cols-[64px_1fr] gap-x-3 gap-y-1 text-text-2">
              <dt className="text-muted">분자</dt>
              <dd className="m-0">{m.numerator}</dd>
              <dt className="text-muted">분모</dt>
              <dd className="m-0">{m.denominator}</dd>
              <dt className="text-muted">원천</dt>
              <dd className="m-0">{m.source}</dd>
            </dl>
          </details>
        ))}
      </div>
    </section>
  );
}
