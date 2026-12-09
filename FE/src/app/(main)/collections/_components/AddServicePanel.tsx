"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { failureText, toApiError } from "@/api/errors";
import { searchMembers } from "@/api/real/memberSearchApi";
import { fetchSearchPage } from "@/api/real/serviceSearchApi";
import { fetchUserServices } from "@/api/real/teamApi";
import type { Service, User } from "@/api/types";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { Button } from "@/components/ui/Button";
import { Tabs } from "@/components/ui/Tabs";
import { fieldClass, inputClass, labelClass } from "@/components/ui/field";
import { FILTER_DEFAULT } from "@/domain/filter";
import { memberKeywordSearch } from "@/domain/memberSearch";
import { useWt } from "@/providers/context";

type Mode = "service" | "member";

/** 후보 서비스에 서비스명과 제작자 이름·공개 아이디를 함께 보여 동명 서비스·동명이인을 구분한다 */
export const makerLabel = (s: Service, users: Record<string, User>): string => {
  if (s.team) return s.team.name;
  const u = users[s.owner];
  return u ? `${u.nick} @${u.handle}` : "";
};

/** 컬렉션에 담을 공개 서비스를 서비스명 또는 제작자(회원)로 찾는다. 이미 담은 서비스는 표시만 하고 누를 수 없다 */
export function AddServicePanel({
  taken,
  onAdd,
}: {
  /** 이미 담긴 서비스 id */
  taken: ReadonlySet<string>;
  onAdd: (serviceId: string, service: Service) => Promise<boolean>;
}) {
  const wt = useWt();
  const [mode, setMode] = useState<Mode>("service");
  const [q, setQ] = useState("");
  const [services, setServices] = useState<Service[]>([]);
  const [members, setMembers] = useState<User[]>([]);
  const [picked, setPicked] = useState<User | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState<string | null>(null);

  useEffect(() => {
    const key = q.trim();
    if (!key || picked) return;
    let live = true;
    const t = setTimeout(async () => {
      try {
        if (mode === "service") {
          const found = realAuth
            ? [
                ...(
                  await fetchSearchPage(
                    {
                      q: key,
                      filter: { ...FILTER_DEFAULT, use: ["live", "stop"] },
                      mobileOnly: false,
                      sort: "rel",
                    },
                    0,
                  )
                ).direct,
              ]
            : wt.publicServices.filter((s) =>
                s.name.toLowerCase().includes(key.toLowerCase()),
              );
          if (live) {
            setServices(found);
            setError("");
          }
        } else {
          const found = realAuth
            ? (await searchMembers(key)).items
            : memberKeywordSearch(Object.values(wt.users), key);
          if (live) {
            setMembers(found);
            setError("");
          }
        }
      } catch (e) {
        if (live) setError(failureText("검색하지", toApiError(e)));
      }
    }, 300);
    return () => {
      live = false;
      clearTimeout(t);
    };
    // 검색어·탭이 바뀔 때만 다시 찾는다(wt 는 매 렌더 새로 만들어진다)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q, mode, picked]);

  const userServices = picked
    ? realAuth
      ? null
      : wt.publicServices.filter((s) => s.owner === picked.id)
    : [];
  const [fetched, setFetched] = useState<Service[]>([]);
  useEffect(() => {
    if (!picked || !realAuth) return;
    let live = true;
    fetchUserServices(picked.id, "all", 0).then(
      (p) => live && setFetched(p.items),
      (e) => live && setError(failureText("서비스를 불러오지", toApiError(e))),
    );
    return () => {
      live = false;
    };
  }, [picked]);

  const list: Service[] =
    mode === "service" ? services : picked ? (userServices ?? fetched) : [];
  const add = async (s: Service) => {
    setBusy(s.id);
    try {
      await onAdd(s.id, s);
    } finally {
      setBusy(null);
    }
  };
  return (
    <div
      className="flex flex-col gap-3 rounded-lg border border-border bg-card p-4"
      data-component="add-service"
    >
      <Tabs
        value={mode}
        onChange={(m) => {
          setMode(m);
          setPicked(null);
          setQ("");
        }}
        items={[
          ["service", "서비스명으로 찾기"],
          ["member", "제작자(회원)로 찾기"],
        ]}
      />
      <div className={fieldClass}>
        <label className={labelClass} htmlFor="add-q">
          {mode === "service" ? "서비스 이름" : "회원 이름 또는 공개 아이디"}
        </label>
        <input
          id="add-q"
          className={inputClass}
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            setPicked(null);
          }}
        />
      </div>
      {error && (
        <p role="alert" className="m-0 text-13 text-wine">
          {error}
        </p>
      )}
      {mode === "member" && !picked && members.length > 0 && q.trim() && (
        <ul className="m-0 flex list-none flex-wrap gap-2 p-0">
          {members.map((m) => (
            <li key={m.id}>
              <Button variant="ghost" size="sm" onClick={() => setPicked(m)}>
                {m.nick} @{m.handle}
              </Button>
            </li>
          ))}
        </ul>
      )}
      {mode === "member" && picked && (
        <p className="m-0 text-13 text-muted">
          {picked.nick} @{picked.handle}의 서비스
          <Button variant="text" size="sm" onClick={() => setPicked(null)}>
            다른 회원 찾기
          </Button>
        </p>
      )}
      <ul className="m-0 grid max-h-[360px] list-none grid-cols-2 gap-2 overflow-y-auto p-0 @max-[560px]/app:grid-cols-1">
        {list.map((s) => (
          <li
            key={s.id}
            className="flex items-center gap-3 rounded-md border border-border px-3 py-2"
          >
            <ServiceIcon s={s} size={36} />
            <span className="min-w-0 flex-1">
              <b className="block truncate">{s.name}</b>
              <span className="block truncate text-12 text-muted">
                {makerLabel(s, wt.users)}
              </span>
            </span>
            <Button
              size="sm"
              variant="ghost"
              disabled={taken.has(s.id) || busy === s.id}
              onClick={() => void add(s)}
            >
              {taken.has(s.id) ? "담김" : "담기"}
            </Button>
          </li>
        ))}
      </ul>
    </div>
  );
}
