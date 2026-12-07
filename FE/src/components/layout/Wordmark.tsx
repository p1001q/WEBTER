import Image from "next/image";
import { RouteLink } from "@/components/ui/RouteLink";
import { BRAND_WORDMARK } from "@/lib/brand";

export function Wordmark({
  onClick,
  size,
  className,
}: {
  onClick?: () => void;
  size?: number;
  className?: string;
}) {
  return (
    <RouteLink
      to="home"
      onClick={onClick}
      aria-label="WEBTER 홈"
      className={`inline-flex shrink-0 items-center text-22 leading-none select-none @max-[560px]/app:text-20${className ? ` ${className}` : ""}`}
      style={size ? { fontSize: size } : undefined}
    >
      <Image
        {...BRAND_WORDMARK}
        alt="WEBTER."
        className="h-[1em] w-auto"
        sizes="(min-width: 1180px) 172px, 140px"
        loading="eager"
      />
    </RouteLink>
  );
}
