"use client";

import { useState, type FormEvent } from "react";
import { toApiError } from "@/api/errors";
import { adminApi, type AiAdminSettings } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import {
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
} from "@/components/ui/field";
import { Pill } from "./AdminParts";
import { AdminQuery, AdminTable } from "./AdminShared";

const krw = (value: number) => `${Math.round(value).toLocaleString("ko-KR")}원`;

/** AI·진단 기능의 사용 스위치·허용 계정·기능별 회원 일일 한도와 이번 달 사용량 */
export function AiSection() {
  const [revision, setRevision] = useState(0);
  return (
    <AdminQuery key={revision} load={() => adminApi.aiSettings()}>
      {(settings) => (
        <AiPanels
          settings={settings}
          refresh={() => setRevision((v) => v + 1)}
        />
      )}
    </AdminQuery>
  );
}

function useAction(refresh: () => void) {
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const run = async (task: () => Promise<unknown>, done: string) => {
    setError("");
    try {
      await task();
      setNotice(done);
      refresh();
    } catch (e) {
      setNotice("");
      setError(toApiError(e).message);
    }
  };
  return { error, notice, run };
}

function AiPanels({
  settings,
  refresh,
}: {
  settings: AiAdminSettings;
  refresh: () => void;
}) {
  const act = useAction(refresh);
  const { access, budget, limits } = settings;
  const [draft, setDraft] = useState({
    autofill: String(limits.autofill),
    launchCheck: String(limits.launchCheck),
    nubi: String(limits.nubi),
  });
  const [username, setUsername] = useState("");
  const used = budget.spentKrw + budget.reservedKrw;
  const ratio = Math.min(100, (used / budget.budgetKrw) * 100);

  const saveLimits = (event: FormEvent) => {
    event.preventDefault();
    const parsed = {
      autofill: Number(draft.autofill),
      launchCheck: Number(draft.launchCheck),
      nubi: Number(draft.nubi),
    };
    act.run(
      () => adminApi.setAiLimits(parsed),
      "한도를 바꾸고 이력에 기록했어요.",
    );
  };

  return (
    <div className="grid gap-4">
      {act.error && (
        <p className="m-0 text-wine" role="alert">
          {act.error}
        </p>
      )}
      {act.notice && (
        <p className="m-0 text-navy" role="status">
          {act.notice}
        </p>
      )}

      <section
        className={`${boxClass} grid gap-3 p-4`}
        aria-label="AI 사용 설정"
      >
        <div className="flex flex-wrap items-center gap-3">
          <div className="min-w-0 flex-1">
            <b>AI 기능 사용 (등록 자동 채우기·누비)</b>
            <p className="m-0 text-13 text-muted">
              외부 AI 공급자의 이용 조건(연령 등)을 확인하기 전까지 꺼 두세요.
              꺼져 있으면 회원에게 AI 버튼이 보이지 않고 수동 등록은 그대로
              동작해요. Launch Check는 이 설정과 무관해요.
            </p>
          </div>
          <Pill tone={access.enabled ? "ok" : "danger"}>
            {access.enabled ? "켜짐" : "꺼짐"}
          </Pill>
          <Button
            size="sm"
            variant={access.enabled ? "danger" : "primary"}
            onClick={() => {
              if (
                window.confirm(
                  access.enabled
                    ? "AI 기능 사용을 끌까요?"
                    : "AI 기능 사용을 켤까요? 공급자 이용 조건을 확인했는지 다시 확인해 주세요.",
                )
              )
                act.run(
                  () =>
                    adminApi.setAiAccess(!access.enabled, access.allowlistOnly),
                  "AI 사용 설정을 바꾸고 이력에 기록했어요.",
                );
            }}
          >
            {access.enabled ? "끄기" : "켜기"}
          </Button>
        </div>
        <label className="flex cursor-pointer items-start gap-2.5 text-14">
          <input
            type="checkbox"
            className="mt-px size-[18px] accent-navy"
            checked={access.allowlistOnly}
            onChange={(event) =>
              act.run(
                () =>
                  adminApi.setAiAccess(access.enabled, event.target.checked),
                "허용 계정 모드를 바꾸고 이력에 기록했어요.",
              )
            }
          />
          <span>
            허용 계정만 사용
            <span className="block text-13 text-muted">
              켜진 상태에서도 아래 목록의 계정만 쓸 수 있어요.
            </span>
          </span>
        </label>
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(event) => {
            event.preventDefault();
            const name = username.trim();
            if (!name) return;
            act.run(async () => {
              await adminApi.allowAiUser(name);
              setUsername("");
            }, "허용 계정을 추가하고 이력에 기록했어요.");
          }}
        >
          <div className={`${fieldClass} w-60`}>
            <label className={labelClass} htmlFor="ai-allow-username">
              허용 계정 추가
            </label>
            <input
              id="ai-allow-username"
              className={inputClass}
              placeholder="공개 아이디"
              maxLength={30}
              value={username}
              onChange={(event) => setUsername(event.target.value)}
            />
          </div>
          <Button
            type="submit"
            size="sm"
            variant="ghost"
            disabled={!username.trim()}
          >
            추가
          </Button>
        </form>
        {access.allowedUsers.length > 0 ? (
          <AdminTable headings={["공개 아이디", "닉네임", ""]}>
            {access.allowedUsers.map((user) => (
              <tr key={user.userId}>
                <td>{user.username}</td>
                <td>{user.nickname}</td>
                <td className="text-right">
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      act.run(
                        () => adminApi.revokeAiUser(user.userId),
                        "허용 계정에서 뺐고 이력에 기록했어요.",
                      )
                    }
                  >
                    빼기
                  </Button>
                </td>
              </tr>
            ))}
          </AdminTable>
        ) : (
          <p className="m-0 text-13 text-muted">허용 계정이 없어요.</p>
        )}
      </section>

      <form
        className={`${boxClass} grid gap-3 p-4`}
        onSubmit={saveLimits}
        aria-label="회원 일일 한도"
      >
        <div>
          <b>회원별 하루 사용 한도</b>
          <p className="m-0 text-13 text-muted">
            한국 시간 매일 0시에 초기화돼요. 0은 해당 기능 중지예요.
          </p>
        </div>
        <div className="grid grid-cols-3 gap-3 max-[640px]:grid-cols-1">
          {(
            [
              ["autofill", "등록 자동 채우기"],
              ["launchCheck", "Launch Check"],
              ["nubi", "누비"],
            ] as const
          ).map(([key, label]) => (
            <div key={key} className={fieldClass}>
              <label className={labelClass} htmlFor={`ai-limit-${key}`}>
                {label}
              </label>
              <input
                id={`ai-limit-${key}`}
                className={inputClass}
                type="number"
                min={0}
                max={key === "nubi" ? 200 : 100}
                value={draft[key]}
                onChange={(event) =>
                  setDraft((d) => ({ ...d, [key]: event.target.value }))
                }
              />
            </div>
          ))}
        </div>
        <div>
          <Button type="submit" size="sm">
            한도 저장
          </Button>
        </div>
      </form>

      <section
        className={`${boxClass} grid gap-2 p-4`}
        aria-label="이번 달 사용량"
      >
        <b>이번 달({budget.month}) AI 사용량</b>
        <p className={helpClass}>
          AI 기능 전체가 월 예산을 함께 써요. 예산에 이르면 새 AI 요청을 막아요.
          환율·세금·공급자 집계 지연을 포함한 실제 청구액과는 다를 수 있어요.
        </p>
        <div
          className="h-2 overflow-hidden rounded-full bg-light"
          role="progressbar"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(ratio)}
          aria-label="월 예산 사용률"
        >
          <div className="h-full bg-navy" style={{ width: `${ratio}%` }} />
        </div>
        <p className="m-0 text-14">
          {krw(used)} / {krw(budget.budgetKrw)}
          <span className="text-muted">
            {" "}
            (확정 {krw(budget.spentKrw)}, 진행·예약 {krw(budget.reservedKrw)})
          </span>
        </p>
        <p className="m-0 text-13 text-muted">
          성공 {budget.successCount}건 · 실패 {budget.failedCount}건
        </p>
      </section>
    </div>
  );
}
