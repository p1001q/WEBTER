import type { ButtonHTMLAttributes } from "react";
import { buttonClass, type ButtonSize } from "./Button";
import { cx } from "@/lib/cx";

/**
 * 오래 걸리는 작업의 버튼. 진행 중에는 버튼의 곤색 부분이 진행률만큼 왼쪽부터 채워지고 "분석 중 42%"처럼 보인다.
 * 진행률(`pct`)은 예상치이며, 끝나면 평소 버튼으로 돌아온다.
 */
export function ProgressButton({
  busy,
  pct,
  idle,
  running,
  size = "md",
  className,
  disabled,
  ...rest
}: {
  busy: boolean;
  pct: number;
  /** 평소 글자 */
  idle: string;
  /** 진행 중 글자(뒤에 % 가 붙는다) */
  running: string;
  size?: ButtonSize;
} & Omit<ButtonHTMLAttributes<HTMLButtonElement>, "children">) {
  const label = busy ? `${running} ${pct}%` : idle;
  if (!busy)
    return (
      <button
        className={cx(buttonClass({ size }), className)}
        disabled={disabled}
        {...rest}
      >
        {label}
      </button>
    );
  return (
    <button
      className={cx(
        buttonClass({ variant: "ghost", size }),
        "relative min-w-32 overflow-hidden",
        className,
      )}
      disabled
      aria-busy="true"
      title={`예상 진행률 ${pct}%`}
      {...rest}
    >
      <span>{label}</span>
      <span
        aria-hidden="true"
        className="absolute inset-0 inline-flex items-center justify-center rounded-pill bg-navy text-white transition-[clip-path] duration-200 ease-linear"
        style={{ clipPath: `inset(0 ${100 - pct}% 0 0)` }}
      >
        {label}
      </span>
    </button>
  );
}
