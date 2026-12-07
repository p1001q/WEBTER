import type { ReactNode } from "react";
import type { NubiVariant } from "@/lib/nubiAssets";
import { Nubi } from "./Nubi";

/** 리뷰·댓글·일지 목록이 비었을 때 보이는 누비와 안내(오류가 아닌 "아직 없어요" 상태) */
export function PanelEmpty({
  children,
  variant = "flop",
}: {
  children: ReactNode;
  variant?: NubiVariant;
}) {
  return (
    <div className="flex flex-col items-center justify-center gap-1 py-6 text-center text-14 text-muted">
      <Nubi variant={variant} size={132} />
      <p className="m-0">{children}</p>
    </div>
  );
}
