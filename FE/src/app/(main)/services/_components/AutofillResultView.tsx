"use client";

import type { ReactNode } from "react";
import type { AutofillResult } from "@/api/real/aiApi";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { Icon } from "@/components/ui/Icon";
import { boxClass } from "@/components/ui/box";
import { CATEGORIES } from "@/domain/options";
import { cx } from "@/lib/cx";
import {
  categoryIds,
  hasAnythingToApply,
  type ApplyPlan,
  type ApplyStatus,
} from "./autofillView";

const STATUS_TEXT: Record<ApplyStatus, string> = {
  apply: "양식에 반영돼요",
  kept: "이미 입력한 값이 있어 그대로 둬요",
  blank: "확인할 수 없어 비워 뒀어요",
};

function Row({
  label,
  status,
  children,
}: {
  label: string;
  status: ApplyStatus;
  children: ReactNode;
}) {
  return (
    <div className="grid gap-1 px-4 py-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <b className="text-13">{label}</b>
        <span
          className={cx(
            "text-12",
            status === "apply" ? "font-semibold text-navy" : "text-muted",
          )}
        >
          {STATUS_TEXT[status]}
        </span>
      </div>
      {status !== "blank" && (
        <div className="text-14 leading-[1.6] break-words whitespace-pre-wrap text-text-2">
          {children}
        </div>
      )}
    </div>
  );
}

/** AI 제안 결과. 빈 항목만 채우고 이미 쓴 값은 그대로 두는 계획을 보여 준 뒤 양식에 반영한다 */
export function AutofillResultView({
  result,
  plan,
  images,
  imagesLoading,
  thumbEmpty,
  pickedImage,
  onPickImage,
  onApply,
  onRetryForce,
  onBack,
}: {
  result: AutofillResult;
  plan: ApplyPlan;
  /** 서버가 가져온 OG 이미지 후보(data 주소) */
  images: string[];
  imagesLoading: boolean;
  /** 양식의 대표 이미지가 비어 있는지 */
  thumbEmpty: boolean;
  pickedImage: number | null;
  onPickImage: (index: number | null) => void;
  onApply: () => void;
  onRetryForce: () => void;
  onBack: () => void;
}) {
  const catNames = categoryIds(result.categories).map(
    (id) => CATEGORIES.find((c) => c.id === id)?.label ?? id,
  );
  const imageStatus: ApplyStatus = !thumbEmpty
    ? "kept"
    : images.length
      ? pickedImage != null
        ? "apply"
        : "blank"
      : "blank";
  const canApply = hasAnythingToApply(plan) || pickedImage != null;
  return (
    <div className="grid gap-4" data-component="autofill-result">
      {result.cached && (
        <Note>
          <Icon name="info" size={16} />
          24시간 이내에 같은 자료로 분석한 결과예요.
          <button
            type="button"
            className="ml-auto font-semibold text-navy underline underline-offset-2"
            onClick={onRetryForce}
          >
            강제 재분석 (횟수 차감)
          </button>
        </Note>
      )}
      {result.notices.map((n) => (
        <Note key={n} tone="butter">
          <Icon name="alert" size={16} />
          {n}
        </Note>
      ))}
      <div className={cx(boxClass, "divide-y divide-border")}>
        <Row label="서비스 이름" status={plan.status.name}>
          {result.name}
        </Row>
        <Row label="한 줄 소개" status={plan.status.tagline}>
          {result.tagline}
        </Row>
        <Row label="상세 설명" status={plan.status.desc}>
          <div className="max-h-40 overflow-y-auto">{result.description}</div>
        </Row>
        <Row label="서비스 용도" status={plan.status.cats}>
          {catNames.join(" · ")}
        </Row>
        <Row label="태그" status={plan.status.tags}>
          {result.tags.map((t) => `#${t}`).join("  ")}
        </Row>
        <div className="grid gap-2 px-4 py-3">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <b className="text-13">대표 이미지 후보 (OG 이미지)</b>
            <span
              className={cx(
                "text-12",
                imageStatus === "apply"
                  ? "font-semibold text-navy"
                  : "text-muted",
              )}
            >
              {!thumbEmpty
                ? "이미 선택한 이미지가 있어 그대로 둬요"
                : imagesLoading
                  ? "이미지를 가져오는 중이에요"
                  : images.length
                    ? pickedImage != null
                      ? "선택한 이미지가 반영돼요"
                      : "쓸 이미지를 고르면 반영돼요"
                    : "가져올 수 있는 이미지가 없어요"}
            </span>
          </div>
          {thumbEmpty && images.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {images.map((src, i) => (
                <button
                  key={src.slice(-32) + i}
                  type="button"
                  aria-pressed={pickedImage === i}
                  aria-label={`이미지 후보 ${i + 1}${pickedImage === i ? " 선택 해제" : " 선택"}`}
                  className={cx(
                    "h-[72px] w-32 overflow-hidden rounded-md border-2 bg-light p-0",
                    pickedImage === i ? "border-navy" : "border-border",
                  )}
                  onClick={() => onPickImage(pickedImage === i ? null : i)}
                >
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={src}
                    alt=""
                    className="size-full object-cover"
                    draggable={false}
                  />
                </button>
              ))}
            </div>
          )}
        </div>
      </div>
      <p className="m-0 text-12 leading-[1.6] text-muted">
        AI 제안은 틀리거나 빠진 내용이 있을 수 있어요. 반영한 뒤 직접 확인하고
        고쳐 주세요. 서비스 이용 가격·유형·버전 정보 같은 항목은 직접 입력해야
        해요.
      </p>
      <div className="flex flex-wrap justify-end gap-2">
        <Button variant="ghost" onClick={onBack}>
          자료 다시 입력
        </Button>
        <Button onClick={onApply} disabled={!canApply}>
          양식에 반영
        </Button>
      </div>
    </div>
  );
}
