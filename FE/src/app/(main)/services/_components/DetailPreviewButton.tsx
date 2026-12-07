"use client";

import { useId, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import type { Service } from "@/api/types";
import { ServiceCard } from "@/components/service/ServiceCard";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { Modal } from "@/components/ui/Modal";
import { DetailPreviewBody } from "./DetailPreviewBody";

/**
 * 서비스 등록·수정 중에 입력한 값으로 상세 페이지가 어떻게 보일지 미리 보여 준다.
 * 등록 전 화면이라 눌러도 아무 일도 일어나지 않게(inert) 막고, 미리보기임을 맨 위에 밝힌다.
 */
export function CardDetailPreview({
  preview,
  footerStart,
}: {
  preview: Service;
  footerStart?: ReactNode;
}) {
  const [open, setOpen] = useState(false);
  const hid = useId();
  const openFromCard = (target: EventTarget) => {
    // 카드 안의 임시 저장 버튼처럼 따로 누르는 요소는 미리보기를 열지 않는다
    if ((target as Element).closest("button, a, input")) return;
    setOpen(true);
  };
  return (
    <>
      <div
        role="button"
        tabIndex={0}
        aria-label="카드를 눌러 상세 페이지 미리보기"
        className="cursor-pointer rounded-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-navy"
        onClick={(e) => openFromCard(e.target)}
        onKeyDown={(e) => {
          if (e.target !== e.currentTarget) return;
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            setOpen(true);
          }
        }}
        data-component="detail-preview-open"
      >
        <ServiceCard
          s={preview}
          previewOnly
          hideRating
          footerStart={footerStart}
        />
      </div>
      <p className="m-0 -mt-1 text-center text-12 text-placeholder">
        카드 클릭 시 상세 페이지를 미리 볼 수 있습니다.
      </p>
      {open &&
        createPortal(
          <Modal
            onClose={() => setOpen(false)}
            width={1040}
            labelledBy={hid}
            blur
            hideClose
          >
            {/* 모달은 앱 본문 밖에 그려지므로 본문 폭 기준 반응형 규칙이 맞게 컨테이너를 다시 만든다 */}
            <div className="@container/shell">
              <div className="@container/app">
                {/* 안내와 닫기 버튼이 한 줄을 이뤄, 아래 상세 화면과 같은 폭 규격을 쓴다 */}
                <div className="mb-5 flex items-center gap-3">
                  <div
                    className="flex min-w-0 flex-1 items-center gap-2 rounded-md bg-navy-50 px-4 py-3 text-14 text-navy"
                    role="status"
                    data-component="detail-preview-banner"
                  >
                    <Icon name="info" size={16} />
                    <b id={hid}>상세 페이지 미리보기</b>
                    <span>
                      입력한 내용으로 만든 화면이에요. 아직 등록되지 않았고,
                      리뷰·댓글과 버튼 동작은 등록 뒤에 사용할 수 있어요.
                    </span>
                  </div>
                  <IconButton
                    className="shrink-0"
                    aria-label="닫기"
                    data-modal-close
                    onClick={() => setOpen(false)}
                  >
                    <Icon name="close" size={18} />
                  </IconButton>
                </div>
                <div inert>
                  <DetailPreviewBody s={preview} />
                </div>
              </div>
            </div>
          </Modal>,
          document.body,
        )}
    </>
  );
}
