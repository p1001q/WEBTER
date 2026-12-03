"use client";

import { useState } from "react";
import type { CategoryId } from "@/api/types";
import { Footer } from "@/components/layout/Footer";
import { MainNav } from "@/components/layout/MainNav";
import { Button } from "@/components/ui/Button";
import { Chip } from "@/components/ui/Chip";
import { EmptyState } from "@/components/ui/EmptyState";
import { Icon } from "@/components/ui/Icon";
import { Switch } from "@/components/ui/Switch";
import { CATEGORIES } from "@/domain/options";
import { useRandomDiscovery } from "@/lib/useRandomDiscovery";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";

/**
 * 랜덤 발견. 전체 또는 서비스 용도 하나를 고르고(모바일에서는 모바일 지원 서비스만 기본 적용, 해제 가능)
 * 공개·운영 중인 서비스 하나를 무작위로 골라 상세로 이동한다. 로그인 없이 쓸 수 있다.
 */
export function RandomScreen() {
  const wt = useWt();
  const { discover, cancel, busy, failed } = useRandomDiscovery();
  const [cat, setCat] = useState<CategoryId | null>(null);
  const [mobileOnly, setMobileOnly] = useState(true);
  const mobile = wt.isMobile && mobileOnly;
  const [none, setNone] = useState(false);
  const go = async () => {
    setNone(false);
    const pick = await discover({ cats: cat ? [cat] : [], mobileOnly: mobile });
    if (!pick) return;
    if (!pick.service) {
      setNone(true);
      return;
    }
    wt.go("detail", {
      id: pick.service.id,
      rnd: cat ?? "all",
      mob: mobile ? "1" : undefined,
    });
  };
  return (
    <>
      <MainNav />
      <div className="page-wrap">
        <ListHead
          title="랜덤 발견"
          desc="조건에 맞는 서비스 중 하나를 무작위로 골라 보여 드려요. 최근에 본 서비스는 다시 나오지 않아요."
        />
        <div className="flex flex-col items-start gap-5 pb-10">
          <div
            className="flex flex-wrap gap-1.5"
            role="group"
            aria-label="서비스 용도"
          >
            <Chip
              on={cat === null}
              className="@max-[560px]/app:min-h-11"
              onClick={() => {
                cancel();
                setCat(null);
              }}
            >
              전체
            </Chip>
            {CATEGORIES.map((c) => (
              <Chip
                key={c.id}
                on={cat === c.id}
                className="@max-[560px]/app:min-h-11"
                onClick={() => {
                  cancel();
                  setCat(c.id);
                }}
              >
                {c.label}
              </Chip>
            ))}
          </div>
          {wt.isMobile && (
            <Switch
              on={mobileOnly}
              onChange={(v) => {
                cancel();
                setMobileOnly(v);
              }}
              label="모바일 지원 서비스만 보기"
            />
          )}
          <Button disabled={busy} onClick={go}>
            <Icon name="spark" size={16} />
            랜덤으로 발견하기
          </Button>
          {failed && (
            <p role="status" className="m-0 text-14 text-muted">
              서비스를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.
            </p>
          )}
        </div>
        {none && (
          <EmptyState
            title="조건에 맞는 서비스가 없어요"
            desc="다른 서비스 용도를 고르거나 모바일 지원 조건을 해제해 보세요."
            icon="filter"
          />
        )}
      </div>
      <Footer />
    </>
  );
}
