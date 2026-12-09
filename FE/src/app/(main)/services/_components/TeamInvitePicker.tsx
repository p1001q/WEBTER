"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { searchMembers } from "@/api/real/memberSearchApi";
import type { User } from "@/api/types";
import { Avatar } from "@/components/ui/Avatar";
import { Icon } from "@/components/ui/Icon";
import {
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
} from "@/components/ui/field";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/**
 * 새 팀과 함께 초대할 팀원 고르기. 이름·아이디로 검색하면 바로 아래에 프로필·닉네임·아이디가 뜨고,
 * 누르면 추가, 다시 누르면 뺀다. 초대는 서비스 등록에 성공한 뒤에 보낸다.
 */
export function TeamInvitePicker({
  value,
  onChange,
}: {
  value: readonly User[];
  onChange: (next: User[]) => void;
}) {
  const wt = useWt();
  const [q, setQ] = useState("");
  const [found, setFound] = useState<User[]>([]);
  useEffect(() => {
    const key = q.trim();
    if (!key || !realAuth) return;
    let live = true;
    const t = setTimeout(async () => {
      try {
        const r = await searchMembers(key);
        if (live)
          setFound(r.items.filter((u) => u.id !== wt.me?.id).slice(0, 8));
      } catch {
        if (live) setFound([]);
      }
    }, 250);
    return () => {
      live = false;
      clearTimeout(t);
    };
    // wt 는 매 렌더 새로 만들어진다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q]);
  const picked = new Set(value.map((u) => u.id));
  const toggle = (u: User) =>
    onChange(
      picked.has(u.id) ? value.filter((x) => x.id !== u.id) : [...value, u],
    );
  const shown = q.trim() ? found : [];
  return (
    <div className={fieldClass} data-component="team-invite">
      <label className={labelClass} htmlFor="team-invite-q">
        팀원 초대 <span className="text-12 font-medium text-muted">선택</span>
      </label>
      <input
        id="team-invite-q"
        className={inputClass}
        value={q}
        onChange={(e) => setQ(e.target.value)}
        placeholder="닉네임 또는 아이디로 검색"
        autoComplete="off"
      />
      {shown.length > 0 && (
        <ul className="m-0 grid max-h-[280px] list-none gap-1 overflow-y-auto rounded-md border border-border bg-card p-1">
          {shown.map((u) => {
            const on = picked.has(u.id);
            return (
              <li key={u.id}>
                <button
                  type="button"
                  aria-pressed={on}
                  onClick={() => toggle(u)}
                  className={cx(
                    "flex w-full items-center gap-2.5 rounded-md border-0 px-2 py-1.5 text-left hover:bg-light",
                    on ? "bg-navy-50" : "bg-transparent",
                  )}
                >
                  <Avatar user={u} size={32} />
                  <span className="min-w-0 flex-1">
                    <b className="block truncate text-14">{u.nick}</b>
                    <span className="block truncate text-12 text-muted">
                      @{u.handle}
                    </span>
                  </span>
                  {on && <Icon name="check" size={16} className="text-navy" />}
                </button>
              </li>
            );
          })}
        </ul>
      )}
      {value.length > 0 && (
        <ul className="m-0 flex list-none flex-wrap gap-1.5 p-0">
          {value.map((u) => (
            <li
              key={u.id}
              className="inline-flex items-center gap-1.5 rounded-pill border border-border bg-card py-1 pr-2 pl-1 text-13"
            >
              <Avatar user={u} size={20} />
              {u.nick}
              <button
                type="button"
                aria-label={`${u.nick} 초대 취소`}
                className="grid size-4 place-items-center border-0 bg-transparent p-0 text-muted"
                onClick={() => toggle(u)}
              >
                <Icon name="close" size={12} />
              </button>
            </li>
          ))}
        </ul>
      )}
      <p className={helpClass}>
        서비스 등록에 성공하면 선택한 회원에게 팀 초대를 보내요. 상대가 수락하면
        팀원이 돼요.
      </p>
    </div>
  );
}
