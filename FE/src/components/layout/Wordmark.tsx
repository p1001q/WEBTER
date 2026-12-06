import { RouteLink } from "@/components/ui/RouteLink";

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
      className={`inline-flex items-baseline text-22 leading-none font-extrabold tracking-[-0.02em] text-ink select-none @max-[560px]/app:text-20${className ? ` ${className}` : ""}`}
      style={size ? { fontSize: size } : undefined}
    >
      WEB<span className="font-medium text-navy">TER</span>
      <span
        className="mb-0.5 ml-[3px] size-1.5 self-end rounded-full border border-ink/8 bg-butter"
        aria-hidden="true"
      />
    </RouteLink>
  );
}
