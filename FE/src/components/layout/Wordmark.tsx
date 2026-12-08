import Image from "next/image";
import { RouteLink } from "@/components/ui/RouteLink";
import { BRAND_WORDMARK } from "@/lib/brand";
import { InteractiveLogo } from "./InteractiveLogo";

export function Wordmark({
  onClick,
  size,
  className,
  interactive = false,
}: {
  onClick?: () => void;
  size?: number;
  className?: string;
  /** 글자 호버 회전과 마침표 클릭 변신을 켠다(헤더 로고) */
  interactive?: boolean;
}) {
  return (
    <RouteLink
      to="home"
      onClick={onClick}
      aria-label="WEBTER 홈"
      className={`inline-flex shrink-0 items-center text-22 leading-none select-none @max-[560px]/app:text-20${className ? ` ${className}` : ""}`}
      style={size ? { fontSize: size } : undefined}
    >
      {interactive ? (
        <InteractiveLogo />
      ) : (
        <Image
          {...BRAND_WORDMARK}
          alt="WEBTER."
          className="h-[1em] w-auto"
          sizes="(min-width: 1180px) 172px, 140px"
          loading="eager"
        />
      )}
    </RouteLink>
  );
}
