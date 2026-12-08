import type { DayRow, Marker, MonthPoint } from "@/domain/creatorAnalytics";
import { fmtCount } from "@/domain/creatorAnalytics";
import { markLabel, type EventMark } from "@/domain/analyticsEvents";

const NAVY = "#35445c";
const WINE = "#823f43";

function niceMax(v: number) {
  if (v <= 0) return 1;
  const p = 10 ** Math.floor(Math.log10(v));
  const f = v / p;
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
}

/**
 * 일별 추이 선 그래프(조회·이용하기 클릭). 버전 변경 시점은 세로 점선으로 표시한다.
 * 점선은 WEBTER에 기록된 시점이며 외부 서비스의 실제 배포 시각이 아니다.
 */
export interface ChartBand {
  from: string;
  to: string;
  label: string;
  tone: "base" | "cur";
}

export function DailyLineChart({
  rows,
  markers,
  events = [],
  bands = [],
}: {
  rows: DayRow[];
  markers: Marker[];
  /** 분석 이벤트(같은 날짜는 하나로 묶인 표시). 직접 기록은 실선, 자동 기록만 있는 날은 점선이다. */
  events?: EventMark[];
  /** 비교 구간 강조(이전·이후 7일 등) */
  bands?: ChartBand[];
}) {
  const W = 720;
  const H = 220;
  const L = 44;
  const R = 12;
  const T = 12;
  const B = 28;
  const max = niceMax(
    Math.max(1, ...rows.flatMap((r) => [r.views, r.launches])),
  );
  const n = rows.length;
  const x = (i: number) =>
    n > 1 ? L + ((W - L - R) * i) / (n - 1) : (L + W - R) / 2;
  const y = (v: number) => T + (H - T - B) * (1 - v / max);
  const line = (pick: (r: DayRow) => number) =>
    rows
      .map(
        (r, i) =>
          `${i === 0 ? "M" : "L"}${x(i).toFixed(1)},${y(pick(r)).toFixed(1)}`,
      )
      .join(" ");
  const every = Math.max(1, Math.ceil(n / 8));
  const index = new Map(rows.map((r, i) => [r.day, i]));
  return (
    <svg
      viewBox={`0 0 ${W} ${H}`}
      role="img"
      aria-label="일별 상세 조회와 이용하기 클릭 추이"
      className="h-auto w-full"
    >
      {[0, 1, 2, 3, 4].map((g) => (
        <g key={g}>
          <line
            x1={L}
            x2={W - R}
            y1={y((max * g) / 4)}
            y2={y((max * g) / 4)}
            stroke="#e7e5df"
          />
          <text
            x={L - 6}
            y={y((max * g) / 4) + 4}
            textAnchor="end"
            fontSize="10"
            fill="#6b6b6b"
          >
            {fmtCount(Math.round((max * g) / 4))}
          </text>
        </g>
      ))}
      {rows.map((r, i) =>
        i % every === 0 ? (
          <text
            key={r.day}
            x={x(i)}
            y={H - 8}
            textAnchor="middle"
            fontSize="10"
            fill="#6b6b6b"
          >
            {r.day.slice(5)}
          </text>
        ) : null,
      )}
      {bands.map((b) => {
        const a = rows.findIndex((r) => r.day >= b.from);
        let z = -1;
        rows.forEach((r, i) => {
          if (r.day <= b.to) z = i;
        });
        if (a < 0 || z < a) return null;
        const half = (W - L - R) / Math.max(n - 1, 1) / 2;
        return (
          <g key={`${b.from}-${b.to}`}>
            <rect
              x={x(a) - half}
              y={T}
              width={x(z) - x(a) + half * 2}
              height={H - T - B}
              fill={b.tone === "base" ? NAVY : WINE}
              fillOpacity={0.07}
            />
            <text
              x={x(a) - half + 4}
              y={H - B - 5}
              fontSize="10"
              fill={b.tone === "base" ? NAVY : WINE}
            >
              {b.label}
            </text>
          </g>
        );
      })}
      {rows.map((r, i) =>
        r.detailStatus === "NOT_COLLECTED" ? null : (
          <rect
            key={`c${r.day}`}
            x={x(i) - (W - L - R) / Math.max(n - 1, 1) / 2}
            y={H - B + 2}
            width={(W - L - R) / Math.max(n - 1, 1)}
            height={3}
            fill="#c9d3e3"
          />
        ),
      )}
      <path
        d={line((r) => r.views)}
        fill="none"
        stroke={NAVY}
        strokeWidth="2"
      />
      <path
        d={line((r) => r.launches)}
        fill="none"
        stroke={WINE}
        strokeWidth="2"
      />
      {markers.map((m) => {
        const i = index.get(m.date);
        if (i === undefined) return null;
        return (
          <g key={m.versionId}>
            <line
              x1={x(i)}
              x2={x(i)}
              y1={T}
              y2={H - B}
              stroke="#6b6b6b"
              strokeDasharray="4 3"
            />
            <text x={x(i) + 3} y={T + 9} fontSize="10" fill="#6b6b6b">
              {m.version}
            </text>
          </g>
        );
      })}
      {events.map((m, k) => {
        const i = index.get(m.date);
        if (i === undefined) return null;
        const px = x(i);
        const anchor = px > W - 120 ? "end" : "start";
        return (
          <g key={`ev${m.date}`}>
            <title>
              {m.items.map((e) => `${m.date} ${e.title}`).join("\n")}
            </title>
            <line
              x1={px}
              x2={px}
              y1={T}
              y2={H - B}
              stroke={m.hasCustom ? "#1f2328" : "#6b6b6b"}
              strokeWidth={m.hasCustom ? 1.5 : 1}
              strokeDasharray={m.hasCustom ? undefined : "4 3"}
            />
            <circle
              cx={px}
              cy={T + 3}
              r={m.items.length > 1 ? 5 : 3.5}
              fill={m.hasCustom ? "#1f2328" : "#fff"}
              stroke={m.hasCustom ? "#1f2328" : "#6b6b6b"}
            />
            <text
              x={anchor === "end" ? px - 8 : px + 8}
              y={T + 7 + (k % 3) * 11}
              textAnchor={anchor}
              fontSize="10"
              fill="#1f2328"
            >
              {markLabel(m)}
            </text>
          </g>
        );
      })}
    </svg>
  );
}

export function Legend({ items }: { items: [string, string][] }) {
  return (
    <div className="flex flex-wrap gap-4 text-12 text-muted">
      {items.map(([color, label]) => (
        <span key={label} className="inline-flex items-center gap-1.5">
          <span
            className="inline-block h-2 w-3 rounded-sm"
            style={{ background: color }}
          />
          {label}
        </span>
      ))}
    </div>
  );
}
export const CHART_COLORS = { views: NAVY, launches: WINE };

/** 세로 막대(요일·시간대). 값이 모두 0이면 빈 막대로 그대로 보여 준다(데이터 없음이 아니라 실제 0). */
export function ColumnBars({
  labels,
  values,
  label,
}: {
  labels: string[];
  values: number[];
  label: string;
}) {
  const W = 720;
  const H = 120;
  const max = niceMax(Math.max(1, ...values));
  const slot = W / values.length;
  return (
    <svg
      viewBox={`0 0 ${W} ${H + 20}`}
      role="img"
      aria-label={label}
      className="h-auto w-full"
    >
      <line x1={0} x2={W} y1={H} y2={H} stroke="#e7e5df" />
      {values.map((v, i) => {
        const h = (H - 14) * (v / max);
        return (
          <g key={i}>
            <title>{`${labels[i] || i}: ${fmtCount(v)}`}</title>
            <rect
              x={slot * i + slot * 0.16}
              y={H - h}
              width={slot * 0.68}
              height={h}
              fill={NAVY}
              rx="2"
            />
            <text
              x={slot * i + slot / 2}
              y={H + 14}
              textAnchor="middle"
              fontSize="10"
              fill="#6b6b6b"
            >
              {labels[i]}
            </text>
          </g>
        );
      })}
    </svg>
  );
}

/** 가로 막대 목록(유입 경로, 이용 경로) */
export function HBars({
  rows,
}: {
  rows: { label: string; value: number; note?: string; color?: string }[];
}) {
  const max = Math.max(1, ...rows.map((r) => r.value));
  return (
    <ul className="m-0 flex list-none flex-col gap-2 p-0">
      {rows.map((r) => (
        <li
          key={r.label}
          className="grid grid-cols-[110px_1fr_auto] items-center gap-3 text-13"
        >
          <span className="truncate">{r.label}</span>
          <span className="h-3 rounded-sm bg-light">
            <span
              className="block h-3 rounded-sm"
              style={{
                width: `${(r.value / max) * 100}%`,
                background: r.color ?? NAVY,
              }}
            />
          </span>
          <span className="tabular-nums">
            {fmtCount(r.value)}
            {r.note ? (
              <span className="ml-1.5 text-muted">{r.note}</span>
            ) : null}
          </span>
        </li>
      ))}
    </ul>
  );
}

/**
 * 월별 전체 성과 추이(선 두 개). 값이 없는 달(미수집·보관 범위 밖)은 0으로 그리지 않고 선을 끊는다.
 * 진행 중인 달은 오늘까지의 값이라 속이 빈 점으로 표시한다.
 */
export function MonthlyTrendChart({
  points,
  seriesKeys,
  labels,
  label,
}: {
  points: MonthPoint[];
  seriesKeys: [string, string];
  labels: [string, string];
  label: string;
}) {
  const W = 720;
  const H = 200;
  const L = 44;
  const R = 12;
  const T = 12;
  const B = 28;
  const val = (p: MonthPoint, k: string) => p.values[k]?.value ?? null;
  const max = niceMax(
    Math.max(
      1,
      ...points.flatMap((p) =>
        seriesKeys.map((k) => val(p, k)).filter((v): v is number => v !== null),
      ),
    ),
  );
  const n = points.length;
  const x = (i: number) =>
    n > 1 ? L + ((W - L - R) * i) / (n - 1) : (L + W - R) / 2;
  const y = (v: number) => T + (H - T - B) * (1 - v / max);
  const path = (k: string) => {
    let d = "";
    let open = false;
    points.forEach((p, i) => {
      const v = val(p, k);
      if (v === null) {
        open = false;
        return;
      }
      d += `${open ? "L" : "M"}${x(i).toFixed(1)},${y(v).toFixed(1)} `;
      open = true;
    });
    return d.trim();
  };
  const colors = [NAVY, WINE];
  return (
    <svg
      viewBox={`0 0 ${W} ${H}`}
      role="img"
      aria-label={label}
      className="h-auto w-full"
    >
      {[0, 1, 2, 3, 4].map((g) => (
        <g key={g}>
          <line
            x1={L}
            x2={W - R}
            y1={y((max * g) / 4)}
            y2={y((max * g) / 4)}
            stroke="#e7e5df"
          />
          <text
            x={L - 6}
            y={y((max * g) / 4) + 4}
            textAnchor="end"
            fontSize="10"
            fill="#6b6b6b"
          >
            {fmtCount(Math.round((max * g) / 4))}
          </text>
        </g>
      ))}
      {points.map((p, i) => (
        <text
          key={p.month}
          x={x(i)}
          y={H - 8}
          textAnchor="middle"
          fontSize="10"
          fill="#6b6b6b"
        >
          {p.month.slice(2)}
        </text>
      ))}
      {seriesKeys.map((k, s) => (
        <g key={k}>
          <path d={path(k)} fill="none" stroke={colors[s]} strokeWidth="2" />
          {points.map((p, i) => {
            const v = val(p, k);
            if (v === null) return null;
            return (
              <circle
                key={p.month}
                cx={x(i)}
                cy={y(v)}
                r="3"
                fill={p.inProgress ? "#fff" : colors[s]}
                stroke={colors[s]}
              >
                <title>{`${p.month} ${labels[s]}: ${fmtCount(v)}${p.inProgress ? " (진행 중, 오늘까지)" : ""}`}</title>
              </circle>
            );
          })}
        </g>
      ))}
    </svg>
  );
}
