import type { Grade } from "@/api/types";
import { fmtNum } from "@/domain/format";
import { GRADE_LABEL, ratioText } from "@/domain/review";
import { cx } from "@/lib/cx";

const TONE: Record<Grade, string> = {
  vpos: "bg-grade-vpos-bg text-grade-vpos-fg",
  pos: "bg-grade-pos-bg text-grade-pos-fg",
  mpos: "border border-like-50 bg-grade-mpos-bg text-grade-mpos-fg",
  mixed: "bg-grade-mixed-bg text-grade-mixed-fg",
  mneg: "border border-sorry-50 bg-grade-mneg-bg text-grade-mneg-fg",
  neg: "bg-grade-neg-bg text-grade-neg-fg",
  vneg: "bg-grade-vneg-bg text-grade-vneg-fg",
  few: "bg-grade-few-bg text-grade-few-fg",
};

/** lg(서비스 카드)는 배경 없이 글자 색으로만 단계를 나타낸다 */
export const GRADE_INK: Record<Grade, string> = {
  vpos: "text-grade-vpos-ink",
  pos: "text-grade-pos-ink",
  mpos: "text-grade-mpos-ink",
  mixed: "text-grade-mixed-ink",
  mneg: "text-grade-mneg-ink",
  neg: "text-grade-neg-ink",
  vneg: "text-grade-vneg-ink",
  few: "text-grade-few-ink",
};

interface GradeBadgeProps {
  grade: Grade;
  count?: number | null;
  ratio?: number | null;
  showRatio?: boolean;
  /** lg: 서비스 카드 하단의 평가. 배경 없이 글자 색만 쓴다 */
  size?: "md" | "lg";
  className?: string;
}

/** 리뷰 평가 등급 배지(8종) */
export function GradeBadge({
  grade,
  count,
  ratio,
  showRatio,
  size = "md",
  className,
}: GradeBadgeProps) {
  return (
    <span
      className={cx(
        "inline-flex items-center gap-[5px] rounded-sm font-bold tracking-[-0.01em] whitespace-nowrap",
        size === "lg" ? "h-[26px] text-[13px]" : "h-[22px] px-2 text-[11.5px]",
        size === "lg" ? GRADE_INK[grade] : TONE[grade],
        className,
      )}
    >
      {GRADE_LABEL[grade]}
      {count != null && <span className="font-medium">({fmtNum(count)})</span>}
      {showRatio && ratio != null && grade !== "few" && (
        <span className="font-medium">· 좋아요 {ratioText(ratio)}</span>
      )}
    </span>
  );
}
