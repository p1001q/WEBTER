"use client";

import { useEffect, useState } from "react";
import { fetchServiceOwner } from "@/api/real/memberSearchApi";
import { fetchUserServices } from "@/api/real/teamApi";
import type { Service, User } from "@/api/types";
import { ServiceCard } from "@/components/service/ServiceCard";
import { Avatar } from "@/components/ui/Avatar";
import { RouteLink } from "@/components/ui/RouteLink";

type Bundle = { user: User; services: Service[]; total: number };

/**
 * 서비스 검색에서 검색어와 아이디·닉네임이 가장 잘 맞는 회원의 개인 서비스 묶음(최신 등록순, 가로 스크롤).
 * 일치 회원이 없거나 서비스가 없거나 불러오지 못하면 아무것도 그리지 않고, 일반 검색 결과는 그 아래에 그대로 이어진다.
 */
export function OwnerServiceBundle({ q }: { q: string }) {
  const [bundle, setBundle] = useState<Bundle | null>(null);
  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const user = await fetchServiceOwner(q);
        if (!user) return null;
        const page = await fetchUserServices(user.id, "personal", 0);
        return page.items.length
          ? { user, services: page.items, total: page.total }
          : null;
      } catch {
        return null;
      }
    })().then((next) => {
      if (alive) setBundle(next);
    });
    return () => {
      alive = false;
    };
  }, [q]);
  if (!bundle) return null;
  const { user, services, total } = bundle;
  return (
    <section
      className="mb-8"
      aria-label={`${user.nick}님의 서비스`}
      data-component="owner-service-bundle"
    >
      <div className="mb-3 flex items-center gap-3">
        <RouteLink
          to="profile"
          params={{ id: user.id }}
          className="flex min-w-0 items-center gap-2.5 hover:underline"
        >
          <Avatar user={user} size={36} />
          <span className="min-w-0">
            <b className="block truncate text-15">{user.nick}</b>
            <span className="font-mono text-12 text-muted">@{user.handle}</span>
          </span>
        </RouteLink>
        <span className="text-13 text-muted">
          님의 서비스 {total.toLocaleString()}개
        </span>
        {total > services.length && (
          <RouteLink
            to="profile"
            params={{ id: user.id }}
            className="ml-auto shrink-0 text-13 font-semibold underline"
          >
            프로필에서 더 보기
          </RouteLink>
        )}
      </div>
      <ul className="m-0 flex list-none snap-x gap-4 overflow-x-auto p-0 pt-2 pb-3 [scrollbar-width:thin]">
        {services.map((s) => (
          <li key={s.id} className="w-[270px] shrink-0 snap-start">
            <ServiceCard s={s} heading="h3" />
          </li>
        ))}
      </ul>
    </section>
  );
}
