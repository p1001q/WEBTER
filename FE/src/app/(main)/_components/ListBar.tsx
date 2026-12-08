import type { ReactNode } from "react";

/**
 * 모음터·소통터의 도구 줄. 급상승·인기·최신의 필터 줄(ListToolbar)과 같은 세로 길이를 가져,
 * 화면을 오가도 제목·설명·도구 줄의 높낮이가 그대로 유지된다. 왼쪽은 선택 컨트롤, 오른쪽은 주요 동작.
 */
export function ListBar({
  start,
  end,
}: {
  start?: ReactNode;
  end?: ReactNode;
}) {
  return (
    <div className="mb-6 flex min-h-[61px] flex-wrap items-center justify-between gap-x-3 gap-y-2 border-b border-border py-3 @max-[560px]/app:py-2">
      <div className="flex flex-wrap items-center gap-2">{start}</div>
      <div className="ml-auto flex flex-wrap items-center justify-end gap-2">
        {end}
      </div>
    </div>
  );
}
