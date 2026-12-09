"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { searchMembers } from "@/api/real/memberSearchApi";
import { fetchSearchPage } from "@/api/real/serviceSearchApi";
import type { Service, User } from "@/api/types";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { Avatar } from "@/components/ui/Avatar";
import { RouteLink } from "@/components/ui/RouteLink";
import { FILTER_DEFAULT } from "@/domain/filter";

/**
 * 검색창에 글자를 입력하는 동안 아래 시트에 바로 보여 주는 결과. 서비스(목록형)와 회원을 정확도 순으로 보이고,
 * 입력이 비면 이 패널 대신 추천·최근 검색어가 보인다.
 */
export function SearchLivePanel({ q }: { q: string }) {
  const key = q.trim();
  const [res, setRes] = useState<{
    key: string;
    services: Service[];
    members: User[];
  } | null>(null);
  useEffect(() => {
    if (!key || !realAuth) return;
    let live = true;
    const t = setTimeout(async () => {
      try {
        const [page, members] = await Promise.all([
          fetchSearchPage(
            {
              q: key,
              filter: { ...FILTER_DEFAULT, use: ["live", "stop"] },
              mobileOnly: false,
              sort: "rel",
            },
            0,
          ),
          searchMembers(key).catch(() => null),
        ]);
        if (live)
          setRes({
            key,
            services: page.direct.slice(0, 8),
            members: members?.items.slice(0, 5) ?? [],
          });
      } catch {
        if (live) setRes({ key, services: [], members: [] });
      }
    }, 250);
    return () => {
      live = false;
      clearTimeout(t);
    };
  }, [key]);
  // 새 검색어의 결과가 오기 전에는 이전 결과를 흐리게 둔다
  const shown = res;
  const stale = !!shown && shown.key !== key;
  if (!shown)
    return (
      <p className="m-0 py-6 text-muted" aria-busy="true">
        찾는 중…
      </p>
    );
  const empty = !shown.services.length && !shown.members.length;
  return (
    <div
      className={stale ? "opacity-60 transition-opacity" : "transition-opacity"}
      data-component="search-live"
    >
      {empty ? (
        <p className="m-0 py-6 text-muted">
          “{shown.key}”에 맞는 서비스나 회원이 없어요.
        </p>
      ) : (
        <div className="grid gap-6">
          {shown.services.length > 0 && (
            <section aria-label="서비스">
              <h3 className="mb-2 text-13 font-bold text-muted">서비스</h3>
              <ul className="m-0 grid list-none gap-1 p-0">
                {shown.services.map((s) => (
                  <li key={s.id}>
                    <RouteLink
                      to="detail"
                      params={{ id: s.id }}
                      className="flex items-center gap-3 rounded-md px-2 py-2 hover:bg-light"
                    >
                      <ServiceIcon s={s} size={40} />
                      <span className="min-w-0 flex-1">
                        <b className="block truncate text-14">{s.name}</b>
                        <span className="block truncate text-12 text-muted">
                          {s.tagline}
                        </span>
                      </span>
                    </RouteLink>
                  </li>
                ))}
              </ul>
            </section>
          )}
          {shown.members.length > 0 && (
            <section aria-label="회원">
              <h3 className="mb-2 text-13 font-bold text-muted">회원</h3>
              <ul className="m-0 grid list-none gap-1 p-0">
                {shown.members.map((u) => (
                  <li key={u.id}>
                    <RouteLink
                      to="profile"
                      params={{ id: u.id }}
                      className="flex items-center gap-3 rounded-md px-2 py-2 hover:bg-light"
                    >
                      <Avatar user={u} size={36} />
                      <span className="min-w-0 flex-1">
                        <b className="block truncate text-14">{u.nick}</b>
                        <span className="block truncate text-12 text-muted">
                          @{u.handle}
                        </span>
                      </span>
                    </RouteLink>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>
      )}
      <p className="mt-4 mb-0 text-12 text-muted">
        Enter를 누르면 전체 검색 결과로 이동해요.
      </p>
    </div>
  );
}
