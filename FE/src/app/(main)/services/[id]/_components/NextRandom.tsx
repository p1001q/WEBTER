"use client";

import { useState } from "react";
import type { CategoryId } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { CAT } from "@/domain/options";
import { useRandomDiscovery } from "@/lib/useRandomDiscovery";
import { useWtUi } from "@/providers/context";

/** 랜덤 발견으로 들어온 상세에서 같은 조건으로 다음 서비스를 뽑는 띠 */
export function NextRandom({
  currentId,
  cat,
  mobileOnly,
}: {
  currentId: string;
  cat?: CategoryId;
  mobileOnly: boolean;
}) {
  const wt = useWtUi();
  const { discover, busy, failed } = useRandomDiscovery();
  const [note, setNote] = useState<string | null>(null);
  const next = async () => {
    setNote(null);
    const pick = await discover({ cats: cat ? [cat] : [], mobileOnly });
    if (!pick) return;
    if (!pick.service) {
      setNote("조건에 맞는 서비스가 더 없어요. 다른 용도를 골라 보세요.");
      return;
    }
    // 후보가 이 서비스 하나뿐이면 같은 화면으로 되돌아가지 않고 안내한다
    if (pick.candidates === 1 && pick.service.id === currentId) {
      setNote(
        "지금 조건에 맞는 서비스는 이 서비스뿐이에요. 다른 용도를 골라 보세요.",
      );
      return;
    }
    wt.go("detail", {
      id: pick.service.id,
      rnd: cat ?? "all",
      mob: mobileOnly ? "1" : undefined,
    });
  };
  return (
    <div
      className="mb-6 flex flex-wrap items-center gap-2.5 rounded-md bg-navy-50 px-4 py-3 text-14 text-navy"
      data-component="random-next"
    >
      <Icon name="spark" size={16} />
      <span>
        랜덤 발견 · {cat ? CAT[cat].label : "전체"}
        {mobileOnly ? " · 모바일 지원" : ""}
      </span>
      <Button size="sm" variant="ghost" disabled={busy} onClick={next}>
        다음 랜덤 서비스
      </Button>
      <RouteLink
        to="random"
        className="font-bold underline underline-offset-[3px]"
      >
        조건 바꾸기
      </RouteLink>
      {(note || failed) && (
        <span role="status" className="w-full text-13 text-text-2">
          {note ?? "서비스를 불러오지 못했어요. 잠시 후 다시 시도해 주세요."}
        </span>
      )}
    </div>
  );
}
