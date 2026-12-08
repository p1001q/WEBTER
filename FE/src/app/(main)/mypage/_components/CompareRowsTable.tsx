import {
  avgText,
  compareCellText,
  compareChangeText,
  isRateRow,
  type CompareRow,
} from "@/domain/creatorAnalytics";

/** 지표별 두 기간 비교 표. 값이 없으면 서버가 준 상태 문구(미수집·보관 범위 밖 등)를 보여 주고 0으로 바꾸지 않는다. */
export function CompareRowsTable({
  rows,
  curLabel,
  prevLabel,
}: {
  rows: CompareRow[];
  curLabel: string;
  prevLabel: string;
}) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[640px] border-collapse text-13">
        <thead>
          <tr className="text-left text-muted">
            <th className="py-1.5 pr-3">지표</th>
            <th className="py-1.5 pr-3 text-right">{curLabel}</th>
            <th className="py-1.5 pr-3 text-right">{prevLabel}</th>
            <th className="py-1.5 pr-3 text-right">변화</th>
            <th className="py-1.5 pr-3 text-right">일평균(현재 / 비교)</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.name} className="border-t border-border">
              <td className="py-1.5 pr-3" title={r.definition}>
                {r.name}
                {r.basis && (
                  <span className="ml-1.5 text-12 text-muted">({r.basis})</span>
                )}
              </td>
              <td className="py-1.5 pr-3 text-right tabular-nums">
                {compareCellText(r.cur, r.curKind, isRateRow(r.name))}
              </td>
              <td className="py-1.5 pr-3 text-right tabular-nums">
                {compareCellText(r.prev, r.prevKind, isRateRow(r.name))}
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
  );
}
