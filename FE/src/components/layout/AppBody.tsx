"use client";

import type { ReactNode } from "react";
import { useWtUi } from "@/providers/context";

/**
 * 사이드바와 본문을 나누는 격자. 사이드바를 떼어 내면(sidebarFolded) 사이드바 칸이 0으로 줄고
 * 본문이 넓어지면서 본문 요소가 가운데 쪽으로 이동한다. 다시 붙이면 원래대로 돌아온다.
 */
export function AppBody({ children }: { children: ReactNode }) {
  const { sidebarFolded } = useWtUi();
  return (
    <div className="app-body" data-folded={sidebarFolded ? "" : undefined}>
      {children}
    </div>
  );
}
