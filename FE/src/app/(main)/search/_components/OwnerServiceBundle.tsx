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
export function OwnerServiceBundle({
  q,
  local,
}: {
  q: string;
  /** 서버 없이 화면 데이터로 찾은 묶음(목업). 있으면 서버에 묻지 않는다 */
  local?: Bundle | null;
}) {
  const [fetched, setBundle] = useState<Bundle | null>(null);
  const bundle = local !== undefined ? local : fetched;
  useEffect(() => {
    if (local !== undefined) return;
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
  }, [q, local]);
  if (!bundle) return null;
  const { user, services, total } = bundle;
  return (
    <section
      className="mb-8"
      aria-label={`${user.nick}님의 서비스`}
      data-component="owner-service-bundle"
    >
      <p className="m-0 mb-2.5 text-13 font-semibold text-text-2">
        해당 회원의 서비스예요
      </p>
      <div className="mb-3 flex items-center gap-3">
        <RouteLink
          to="profile"
          params={{ id: user.id }}
          aria-label={`${user.nick} 프로필`}
          className="shrink-0"
        >
          <Avatar user={user} size={40} />
        </RouteLink>
        <div className="min-w-0">
          <RouteLink
            to="profile"
            params={{ id: user.id }}
            className="block truncate font-mono text-11 leading-none text-muted hover:underline"
          >
            @{user.handle}
          </RouteLink>
          <p className="m-0 mt-1 flex min-w-0 items-baseline gap-1 text-15 leading-[1.4]">
            <RouteLink
              to="profile"
              params={{ id: user.id }}
              className="truncate font-bold hover:underline"
            >
              {user.nick}
            </RouteLink>
            <span className="shrink-0 text-muted">
              님의 서비스 {total.toLocaleString()}개
            </span>
          </p>
        </div>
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
      <p className="m-0 mt-5 border-t border-light pt-5 text-13 font-semibold text-text-2">
        검색어와 일치하는 서비스예요
      </p>
    </section>
  );
}
