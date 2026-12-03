"use client";

import { useState } from "react";
import { inquiryApi, type SanctionOverview } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Button } from "@/components/ui/Button";
import { counterClass, textareaClass } from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Note } from "@/components/ui/Note";
import { SANCTION_ACTION_LABEL } from "@/domain/community";
import { fmtDate } from "@/domain/format";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { InquiryRow } from "../../support/_components/SupportScreen";

const STATUS_TEXT: Record<SanctionOverview["accountStatus"], string> = {
  ACTIVE: "제한 없음",
  REGISTRATION_RESTRICTED: "서비스 등록 제한",
  SUSPENDED: "이용 정지",
};

/**
 * 제재 회원의 제한적 이의 제기. 본인의 제재 내역, 이의 제기 등록, 운영진 답변 확인만 할 수 있다.
 * 이의 제기를 낸다고 다른 기능의 제한이 풀리지는 않으며 다른 회원의 정보는 볼 수 없다.
 */
export function SanctionScreen() {
  const wt = useWt();
  const state = useLoad(() => inquiryApi.sanction(), wt.me?.id ?? "");
  return (
    <>
      <LoadView state={state} retry={state.retry}>
        {(data) => <Body data={data} reload={state.reload} />}
      </LoadView>
      <Footer />
    </>
  );
}

function Body({
  data,
  reload,
}: {
  data: SanctionOverview;
  reload: () => void;
}) {
  const wt = useWt();
  const [body, setBody] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const pending = data.appeals.some((a) => a.status !== "ANSWERED");
  const eligible = data.accountStatus !== "ACTIVE" || data.history.length > 0;
  const submit = async () => {
    setError("");
    setBusy(true);
    try {
      await inquiryApi.appeal(body.trim());
      setBody("");
      wt.toast("이의 제기를 접수했어요.");
      reload();
    } catch (e) {
      setError(failureText("이의 제기를 접수하지", toApiError(e)));
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="page-wrap">
      <ListHead
        title="제재·이의 제기"
        desc="내 계정의 제재 현황을 확인하고 운영진에게 이의를 제기해요."
      />
      <div className="flex max-w-[760px] flex-col gap-5 pb-12">
        <section className="rounded-lg border border-border bg-card p-5">
          <h2 className="m-0 mb-2 text-[17px] font-extrabold">내 계정 상태</h2>
          <p className="m-0 text-15">
            <b>{STATUS_TEXT[data.accountStatus]}</b>
            {data.restrictionReason && (
              <span className="text-text-2"> · {data.restrictionReason}</span>
            )}
          </p>
          {data.history.length > 0 ? (
            <ul className="m-0 mt-3 flex list-none flex-col gap-2 p-0">
              {data.history.map((h) => (
                <li
                  key={`${h.type}-${h.createdAt}`}
                  className="flex flex-wrap gap-2 text-14"
                >
                  <b>{SANCTION_ACTION_LABEL[h.type] ?? h.type}</b>
                  <span className="min-w-0 flex-1 text-text-2">{h.reason}</span>
                  <span className="font-mono text-12 text-muted">
                    {fmtDate(h.createdAt)}
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="m-0 mt-2 text-14 text-muted">제재 내역이 없어요.</p>
          )}
        </section>
        {data.accountStatus === "SUSPENDED" && (
          <Note tone="wine">
            이용이 정지된 동안에는 글쓰기·반응·서비스 등록 같은 기능을 쓸 수
            없어요. 이 화면에서는 내 제재 내역 확인과 이의 제기, 답변 확인만 할
            수 있어요.
          </Note>
        )}
        <section className="rounded-lg border border-border bg-card p-5">
          <h2 className="m-0 mb-1 text-[17px] font-extrabold">이의 제기</h2>
          {!eligible ? (
            <p className="m-0 text-14 text-muted">
              이의 제기할 제재 내역이 없어요.
            </p>
          ) : pending ? (
            <p className="m-0 text-14 text-muted">
              답변을 기다리는 이의 제기가 있어요. 답변을 받은 뒤에 다시 낼 수
              있어요.
            </p>
          ) : (
            <form
              className="flex flex-col gap-3"
              onSubmit={(e) => {
                e.preventDefault();
                if (body.trim()) void submit();
              }}
            >
              <label className="flex flex-col gap-2">
                <span className="flex items-center text-14 font-bold">
                  이의 내용
                  <span className={counterClass}>{body.length}/2000</span>
                </span>
                <textarea
                  className={`${textareaClass} min-h-[140px]`}
                  value={body}
                  maxLength={2000}
                  onChange={(e) => setBody(e.target.value)}
                  placeholder="제재가 부당하다고 생각하는 이유를 적어 주세요"
                />
              </label>
              <FieldMessage state="err">{error}</FieldMessage>
              <div>
                <Button type="submit" disabled={busy || !body.trim()}>
                  {busy ? "접수 중" : "이의 제기하기"}
                </Button>
              </div>
            </form>
          )}
        </section>
        {data.appeals.length > 0 && (
          <section>
            <h2 className="m-0 mb-2 text-[17px] font-extrabold">
              내 이의 제기
            </h2>
            <ul className="m-0 flex list-none flex-col gap-2 p-0">
              {data.appeals.map((a) => (
                <InquiryRow key={a.id} q={a} />
              ))}
            </ul>
          </section>
        )}
      </div>
    </div>
  );
}
