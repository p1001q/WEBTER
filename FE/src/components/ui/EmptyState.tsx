"use client";

import { Button } from "./Button";
import { Icon, type IconName } from "./Icon";
import type { NubiVariant } from "@/lib/nubiAssets";
import { Nubi } from "./Nubi";

interface EmptyStateProps {
  title: string;
  desc: string;
  action?: string;
  onAction?: () => void;
  icon?: IconName;
  /** true: 검색 결과 없음 누비, 이름: 그 누비, false: 아이콘. 기본은 "아직 없어요" 누비 */
  nubi?: boolean | NubiVariant;
}

export function EmptyState({
  title,
  desc,
  action,
  onAction,
  icon = "search",
  nubi = "flop",
}: EmptyStateProps) {
  return (
    <div className="flex flex-col items-center gap-1.5 px-5 py-16 text-center text-muted">
      {nubi ? (
        <Nubi variant={nubi === true ? "empty" : nubi} />
      ) : (
        <span className="mb-2 grid size-[52px] place-items-center rounded-full bg-light">
          <Icon name={icon} size={22} />
        </span>
      )}
      <b className="text-[17px] text-ink">{title}</b>
      <span className="whitespace-pre-line">{desc}</span>
      {action && (
        <Button variant="ghost" className="mt-3" onClick={onAction}>
          {action}
        </Button>
      )}
    </div>
  );
}
