"use client";

import Link from "next/link";
import type { ComponentProps } from "react";
import { pathFor, type RouteName, type RouteParams } from "@/lib/routes";
import { analyticsNavigate } from "@/lib/analyticsRuntime";

type RouteLinkProps = { to: RouteName; params?: RouteParams } & Omit<
  ComponentProps<typeof Link>,
  "href"
>;

/** 화면 이름과 파라미터로 이동하는 내부 링크 */
export function RouteLink({ to, params, onClick, ...rest }: RouteLinkProps) {
  const href = pathFor(to, params);
  return (
    <Link
      href={href}
      {...rest}
      onClick={(event) => {
        onClick?.(event);
        if (
          event.defaultPrevented ||
          event.button !== 0 ||
          event.metaKey ||
          event.ctrlKey ||
          event.shiftKey ||
          event.altKey ||
          rest.target === "_blank"
        )
          return;
        if (analyticsNavigate(href, Boolean(rest.replace)))
          event.preventDefault();
      }}
    />
  );
}
