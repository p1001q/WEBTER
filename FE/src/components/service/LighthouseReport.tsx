import type { QualityDetails, QualityScores } from "@/api/real/qualityApi";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";

/** Lighthouse 와 같은 색 기준: 90 이상 초록, 50~89 주황, 50 미만 빨강 */
const tone = (v: number | null) =>
  v == null
    ? { ink: "#9a9a9a", ring: "#d9d9d9", tint: "#f3f3f3" }
    : v >= 90
      ? { ink: "#0a8f4e", ring: "#0cce6b", tint: "#e6f9ef" }
      : v >= 50
        ? { ink: "#c33300", ring: "#ffa400", tint: "#fff4e0" }
        : { ink: "#c7221f", ring: "#ff4e42", tint: "#ffe9e7" };

const GAUGES = [
  ["performance", "성능"],
  ["accessibility", "접근성"],
  ["bestPractices", "권장사항"],
  ["seo", "검색엔진 최적화"],
] as const;

/** 숫자 하나만 담은 작은 점수 아이콘(Lighthouse 와 같은 색 기준) */
export function ScoreDial({
  value,
  size = 44,
  label,
}: {
  value: number;
  size?: number;
  label: string;
}) {
  const t = tone(value);
  const r = 34;
  const c = 2 * Math.PI * r;
  return (
    <svg
      viewBox="0 0 80 80"
      width={size}
      height={size}
      role="img"
      aria-label={`${label} ${value}점`}
    >
      <circle
        cx="40"
        cy="40"
        r={r}
        fill={t.tint}
        stroke="#e8e8e8"
        strokeWidth="6"
      />
      <circle
        cx="40"
        cy="40"
        r={r}
        fill="none"
        stroke={t.ring}
        strokeWidth="6"
        strokeLinecap="round"
        strokeDasharray={`${(c * value) / 100} ${c}`}
        transform="rotate(-90 40 40)"
      />
      <text
        x="40"
        y="51"
        textAnchor="middle"
        fontSize="30"
        fontWeight="600"
        fill={t.ink}
      >
        {value}
      </text>
    </svg>
  );
}

function Gauge({ label, value }: { label: string; value: number | null }) {
  const t = tone(value);
  const r = 34;
  const c = 2 * Math.PI * r;
  return (
    <div className="grid justify-items-center gap-1.5">
      <svg
        viewBox="0 0 80 80"
        className="size-[84px]"
        role="img"
        aria-label={`${label} ${value == null ? "측정 안 됨" : `${value}점`}`}
      >
        <circle
          cx="40"
          cy="40"
          r={r}
          fill={t.tint}
          stroke="#e8e8e8"
          strokeWidth="5"
        />
        {value != null && (
          <circle
            cx="40"
            cy="40"
            r={r}
            fill="none"
            stroke={t.ring}
            strokeWidth="5"
            strokeLinecap="round"
            strokeDasharray={`${(c * value) / 100} ${c}`}
            transform="rotate(-90 40 40)"
          />
        )}
        <text
          x="40"
          y="48"
          textAnchor="middle"
          fontSize="26"
          fontWeight="500"
          fill={t.ink}
        >
          {value == null ? "-" : value}
        </text>
      </svg>
      <span className="text-center text-13 leading-tight text-text-2">
        {label}
      </span>
    </div>
  );
}

/** 지표 점수 표시: 초록 동그라미 · 주황 네모 · 빨강 세모 */
function Mark({ score }: { score: number | null }) {
  const t = tone(score);
  if (score == null)
    return <span className="size-2.5 rounded-full bg-[#d9d9d9]" />;
  if (score >= 90)
    return (
      <span className="size-2.5 rounded-full" style={{ background: t.ring }} />
    );
  if (score >= 50)
    return <span className="size-2.5" style={{ background: t.ring }} />;
  return (
    <span
      className="size-0 border-x-[6px] border-b-[10px] border-x-transparent"
      style={{ borderBottomColor: t.ring }}
    />
  );
}

/**
 * Google PageSpeed(Lighthouse) 결과를 우리 화면 안에서 라이트 모드로 그대로 보여 준다. 네 점수의 원형 표시와
 * 성능 측정 항목(FCP·LCP·TBT·CLS·Speed Index)의 값과 색을 Lighthouse 와 같은 기준으로 그린다.
 */
export function LighthouseReport({
  scores,
  metrics,
}: {
  scores: QualityScores;
  metrics: QualityDetails["metrics"];
}) {
  return (
    <div
      className={cx(boxClass, "grid gap-5 bg-white p-5")}
      data-component="lighthouse-report"
    >
      <div className="grid grid-cols-4 gap-2 @max-[560px]/app:grid-cols-2 @max-[560px]/app:gap-y-4">
        {GAUGES.map(([k, label]) => (
          <Gauge key={k} label={label} value={scores[k]} />
        ))}
      </div>
      <div className="flex flex-wrap justify-center gap-x-5 gap-y-1 text-12 text-text-3">
        <span className="inline-flex items-center gap-1.5">
          <span className="size-0 border-x-[5px] border-b-[8px] border-x-transparent border-b-[#ff4e42]" />
          0-49
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="size-2 bg-[#ffa400]" />
          50-89
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="size-2 rounded-full bg-[#0cce6b]" />
          90-100
        </span>
      </div>
      {metrics.length > 0 && (
        <div className="grid gap-2">
          <b className="text-13 text-text-2">성능 측정 항목</b>
          <ul className="m-0 grid list-none grid-cols-2 gap-x-6 gap-y-3 border-t border-border p-0 pt-3 @max-[560px]/app:grid-cols-1">
            {metrics.map((m) => (
              <li key={m.id} className="flex items-start gap-2.5">
                <span className="mt-1.5 grid w-3 place-items-center">
                  <Mark score={m.score} />
                </span>
                <span className="grid min-w-0">
                  <span className="text-13 text-text-2">{m.label}</span>
                  <b
                    className="text-20 font-medium"
                    style={{ color: tone(m.score).ink }}
                  >
                    {m.value || "-"}
                  </b>
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
