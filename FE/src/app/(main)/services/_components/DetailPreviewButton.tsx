"use client";

import { useId, useState } from "react";
import type { Service } from "@/api/types";
import { Gallery } from "@/components/service/Gallery";
import { MakerCardBody } from "@/components/service/MakerLink";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import { boxClass } from "@/components/ui/box";
import { helpClass } from "@/components/ui/field";
import { ServiceIntroduction } from "../[id]/_components/ServiceIntroduction";
import { ServiceOverview } from "../[id]/_components/ServiceOverview";

/**
 * 서비스 등록·수정 중에 입력한 값으로 상세 페이지가 어떻게 보일지 미리 보여 준다.
 * 등록 전 화면이라 눌러도 아무 일도 일어나지 않게(inert) 막고, 미리보기임을 맨 위에 밝힌다.
 */
export function DetailPreviewButton({ preview }: { preview: Service }) {
  const [open, setOpen] = useState(false);
  const hid = useId();
  return (
    <>
      <Button
        variant="ghost"
        size="sm"
        className="self-start"
        onClick={() => setOpen(true)}
        data-component="detail-preview-open"
      >
        <Icon name="eye" size={14} />
        상세 페이지 미리보기
      </Button>
      {open && (
        <Modal onClose={() => setOpen(false)} width={1040} labelledBy={hid}>
          <div
            className="mb-5 flex items-center gap-2 rounded-md bg-navy-50 px-4 py-3 text-14 text-navy"
            role="status"
            data-component="detail-preview-banner"
          >
            <Icon name="info" size={16} />
            <b id={hid}>상세 페이지 미리보기</b>
            <span>
              입력한 내용으로 만든 화면이에요. 아직 등록되지 않았고, 리뷰·댓글과
              버튼 동작은 등록 뒤에 사용할 수 있어요.
            </span>
          </div>
          <div inert className="pointer-events-none select-none">
            <ServiceOverview s={preview} isOwner={false} />
            <Gallery s={preview} />
            <div className="mt-6 grid grid-cols-[minmax(0,1fr)_var(--spacing-detail-cta)] items-start gap-10 @max-[860px]/app:grid-cols-1">
              <div className="min-w-0">
                <ServiceIntroduction
                  description={preview.desc}
                  tags={preview.tags}
                />
              </div>
              <div
                className={`${boxClass} flex flex-col gap-3 p-6`}
                data-component="maker-card"
              >
                <div className={helpClass}>제작자</div>
                <MakerCardBody s={preview} />
              </div>
            </div>
          </div>
        </Modal>
      )}
    </>
  );
}
