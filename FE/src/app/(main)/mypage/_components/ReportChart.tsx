import { fmtCount, NO_DATA_TEXT, type DayPoint } from "@/domain/creatorReport";

const W = 320;
const H = 72;

/**
 * 일별 값 막대 그래프 하나. 0건인 날은 가는 선으로, 집계가 없는 날(서비스 등록 이전)은 옅은 칸으로 구분해
 * 미수집을 0으로 보이지 않는다. 막대마다 날짜와 값이 툴팁으로 뜬다.
 */
export function ReportChart({
  points,
  label,
}: {
  points: readonly DayPoint[];
  label: string;
}) {
  const n = Math.max(points.length, 1);
  const slot = W / n;
  const bar = Math.max(1, slot * 0.72);
  const max = Math.max(1, ...points.map((p) => p.value ?? 0));
  return (
    <div>
      <svg
        viewBox={`0 0 ${W} ${H}`}
        role="img"
        aria-label={`일별 ${label} 추이`}
        className="block h-auto w-full text-navy"
      >
        {points.map((p, i) => {
          const x = i * slot + (slot - bar) / 2;
          const text = `${p.day} · ${p.value === null ? NO_DATA_TEXT : fmtCount(p.value)}`;
          if (p.value === null)
            return (
              <rect
                key={p.day}
                x={i * slot}
                y={0}
                width={slot}
                height={H}
                fill="#f1efe9"
              >
                <title>{text}</title>
              </rect>
            );
          const h = p.value === 0 ? 1 : Math.max(2, (p.value / max) * (H - 4));
          return (
            <rect
              key={p.day}
              x={x}
              y={H - h}
              width={bar}
              height={h}
              rx={bar > 3 ? 1 : 0}
              fill="currentColor"
              opacity={p.value === 0 ? 0.35 : 1}
            >
              <title>{text}</title>
            </rect>
          );
        })}
        <line x1={0} x2={W} y1={H - 0.5} y2={H - 0.5} stroke="#e7e5df" />
      </svg>
      <div className="mt-1 flex justify-between text-11 text-muted">
        <span>{points[0]?.day.slice(5)}</span>
        <span>{points[points.length - 1]?.day.slice(5)}</span>
      </div>
    </div>
  );
}
