import type { Service } from "@/api/types";
import { CAT } from "@/domain/options";
import { ServiceIcon } from "./ServiceIcon";

/** 서비스를 알아보기 쉽게 보여 주는 작은 카드(일지 작성에서 선택한 서비스 확인 등) */
export function ServiceMiniCard({ s }: { s: Service }) {
  const c = CAT[s.cats[0]];
  return (
    <div
      className="flex min-w-0 items-center gap-3 rounded-md border border-border bg-card p-3"
      data-component="service-mini-card"
    >
      <ServiceIcon s={s} size={48} />
      <div className="min-w-0">
        <div className="text-12 text-muted">
          {c.label}
          {s.team ? ` · ${s.team.name}` : ""}
        </div>
        <b className="block truncate text-15">{s.name}</b>
        <p className="m-0 truncate text-13 text-text-2">{s.tagline}</p>
      </div>
    </div>
  );
}
