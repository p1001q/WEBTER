import type { ButtonHTMLAttributes } from "react";
import { cx } from "@/lib/cx";
import { Icon } from "./Icon";

/** 내 리뷰·댓글 옆에 붙는 아이콘 전용 수정·삭제 버튼. 마우스를 올리면 수정은 파랑, 삭제는 빨강으로 진해진다 */
export function RowActionIcon({
  kind,
  label,
  className,
  ...rest
}: {
  kind: "edit" | "delete";
  label: string;
} & ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      type="button"
      aria-label={label}
      data-tip={label}
      className={cx(
        "grid size-7 place-items-center rounded-sm text-muted transition-colors duration-150",
        kind === "edit"
          ? "hover:bg-sorry-50 hover:text-sorry"
          : "hover:bg-[#fbeeed] hover:text-[#c2332f]",
        className,
      )}
      {...rest}
    >
      <Icon name={kind === "edit" ? "edit" : "trash"} size={15} />
    </button>
  );
}
