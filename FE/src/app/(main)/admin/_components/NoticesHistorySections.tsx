"use client";

import { useState, type FormEvent } from "react";
import { toApiError } from "@/api/errors";
import {
  adminApi,
  type AdminNotice,
  type ModerationAction,
} from "@/api/real/adminApi";
import { noticeApi } from "@/api/real/noticeApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import {
  checkClass,
  fieldClass,
  inputClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { RouteLink } from "@/components/ui/RouteLink";
import {
  AUDIT_ACTION_LABEL,
  AUDIT_TARGET_LABEL,
  describeState,
  NOTICE_BODY_MAX,
  NOTICE_KIND_LABEL,
  NOTICE_NOTIFY_LABEL,
  NOTICE_TITLE_MAX,
  type NoticeKind,
  type NoticeNotify,
} from "@/domain/admin";
import { FilterBar, Pill, ReasonForm, StateLines } from "./AdminParts";
import {
  actionName,
  AdminQuery,
  AdminTable,
  dateTime,
  PageControls,
  targetName,
} from "./AdminShared";

const kinds = Object.keys(NOTICE_KIND_LABEL) as NoticeKind[];

/** 공지 작성·수정 폼. 알림은 작성할 때만 고르고, 수정으로는 다시 보내지 않아요 */
function NoticeForm({
  initial,
  onDone,
  onCancel,
}: {
  initial?: { id: number; kind: NoticeKind; title: string; body: string };
  onDone: (message: string) => void;
  onCancel?: () => void;
}) {
  const [kind, setKind] = useState<NoticeKind>(initial?.kind ?? "GENERAL");
  const [title, setTitle] = useState(initial?.title ?? "");
  const [body, setBody] = useState(initial?.body ?? "");
  const [pinned, setPinned] = useState(false);
  const [notifyMode, setNotifyMode] = useState<NoticeNotify>("NONE");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !body.trim() || busy) return;
    if (
      !initial &&
      notifyMode !== "NONE" &&
      !window.confirm(
        "알림은 올릴 때 한 번만 보내고, 이후 수정해도 다시 보내지 않아요. 지금 알림과 함께 올릴까요?",
      )
    )
      return;
    setBusy(true);
    setError("");
    try {
      if (initial) {
        await adminApi.updateNotice(initial.id, {
          kind,
          title: title.trim(),
          body: body.trim(),
        });
        onDone("공지를 수정했어요. 알림은 다시 보내지 않았어요.");
      } else {
        const created = await adminApi.createNotice({
          kind,
          title: title.trim(),
          body: body.trim(),
          pinned,
          notifyMode,
        });
        setTitle("");
        setBody("");
        onDone(
          created.notifiedCount === null
            ? "공지를 올렸어요."
            : `공지를 올리고 ${created.notifiedCount}명에게 알림을 보냈어요.`,
        );
      }
    } catch (err) {
      setError(toApiError(err).message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <form className={`${boxClass} grid gap-3 p-4`} onSubmit={submit}>
      <h3 className="m-0 text-16 font-bold">
        {initial ? "공지 수정" : "새 공지 작성"}
      </h3>
      <fieldset className="m-0 grid min-w-0 gap-3 border-0 p-0" disabled={busy}>
        <label className={fieldClass}>
          <span className={labelClass}>종류</span>
          <select
            className={selectClass}
            value={kind}
            onChange={(e) => setKind(e.target.value as NoticeKind)}
          >
            {kinds.map((k) => (
              <option key={k} value={k}>
                {NOTICE_KIND_LABEL[k]}
              </option>
            ))}
          </select>
        </label>
        <label className={fieldClass}>
          <span className={labelClass}>제목</span>
          <input
            className={inputClass}
            value={title}
            maxLength={NOTICE_TITLE_MAX}
            required
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>
        <label className={fieldClass}>
          <span className={labelClass}>본문</span>
          <textarea
            className={textareaClass}
            value={body}
            maxLength={NOTICE_BODY_MAX}
            required
            onChange={(e) => setBody(e.target.value)}
          />
        </label>
        {!initial && (
          <>
            <label className={checkClass}>
              <input
                type="checkbox"
                checked={pinned}
                onChange={(e) => setPinned(e.target.checked)}
              />
              <span>목록 상단에 고정</span>
            </label>
            <label className={fieldClass}>
              <span className={labelClass}>내부 알림</span>
              <select
                className={selectClass}
                value={notifyMode}
                onChange={(e) => setNotifyMode(e.target.value as NoticeNotify)}
              >
                {(Object.keys(NOTICE_NOTIFY_LABEL) as NoticeNotify[]).map(
                  (m) => (
                    <option key={m} value={m}>
                      {NOTICE_NOTIFY_LABEL[m]}
                    </option>
                  ),
                )}
              </select>
            </label>
            <p className="m-0 text-13 text-muted">
              일반 공지 알림은 회원이 알림 설정에서 끌 수 있고, 필수 운영 안내는
              끌 수 없어요. 보안·점검처럼 꼭 알려야 할 때만 필수 운영 안내를
              쓰세요. 예약 발송·개인별 공지·이메일/푸시는 없어요.
            </p>
          </>
        )}
        {error && (
          <p className="m-0 text-wine" role="alert">
            {error}
          </p>
        )}
        <div className="flex gap-2">
          <Button
            type="submit"
            disabled={busy || !title.trim() || !body.trim()}
          >
            {busy ? "처리 중…" : initial ? "수정 저장" : "공지 올리기"}
          </Button>
          {onCancel && (
            <Button type="button" variant="ghost" onClick={onCancel}>
              취소
            </Button>
          )}
        </div>
      </fieldset>
    </form>
  );
}

export function NoticesSection() {
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [editing, setEditing] = useState<AdminNotice & { body?: string }>();
  const [deleting, setDeleting] = useState<AdminNotice>();
  const refresh = (message: string) => {
    setNotice(message);
    setEditing(undefined);
    setDeleting(undefined);
    setRevision((v) => v + 1);
  };
  const run = async (task: () => Promise<unknown>, done: string) => {
    setError("");
    try {
      await task();
      refresh(done);
    } catch (e) {
      setError(toApiError(e).message);
    }
  };
  return (
    <div className="grid gap-4">
      {notice && (
        <p className="m-0 text-14 text-navy" role="status">
          {notice}
        </p>
      )}
      {error && (
        <p className="m-0 text-wine" role="alert">
          {error}
        </p>
      )}
      {editing ? (
        <NoticeEditor
          key={editing.id}
          target={editing}
          onDone={refresh}
          onCancel={() => setEditing(undefined)}
        />
      ) : (
        <NoticeForm onDone={refresh} />
      )}
      {deleting && (
        <ReasonForm
          label={`'${deleting.title}' 삭제 사유(되돌릴 수 없어요)`}
          submitLabel="공지 삭제"
          danger
          onSubmit={async (reason) => {
            await adminApi.deleteNotice(deleting.id, reason);
            refresh("공지를 삭제하고 이력에 기록했어요.");
          }}
          onCancel={() => setDeleting(undefined)}
        />
      )}
      <p className="m-0 text-13 text-muted">
        공개 화면에서는{" "}
        <RouteLink
          to="notices"
          className="font-semibold text-navy hover:underline"
        >
          공지사항
        </RouteLink>
        으로 보여요.
      </p>
      <AdminQuery
        key={`${page}:${revision}`}
        load={() => adminApi.notices(page)}
      >
        {({ items, hasNext }) => (
          <>
            {items.length ? (
              <AdminTable headings={["공지", "종류", "알림", "작성일", "조치"]}>
                {items.map((n) => (
                  <tr key={n.id}>
                    <td>
                      {n.pinned && <Pill tone="warn">고정</Pill>} {n.title}
                    </td>
                    <td>{NOTICE_KIND_LABEL[n.kind]}</td>
                    <td className="text-13">
                      {n.notifyMode === "NONE"
                        ? "보내지 않음"
                        : `${NOTICE_NOTIFY_LABEL[n.notifyMode]} · ${n.notifiedCount ?? 0}명`}
                    </td>
                    <td>{dateTime(n.createdAt)}</td>
                    <td className="whitespace-nowrap">
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() => setEditing(n)}
                      >
                        수정
                      </Button>{" "}
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() =>
                          run(
                            () => adminApi.pinNotice(n.id, !n.pinned),
                            n.pinned
                              ? "상단 고정을 풀었어요."
                              : "상단에 고정했어요.",
                          )
                        }
                      >
                        {n.pinned ? "고정 해제" : "상단 고정"}
                      </Button>{" "}
                      <Button
                        size="sm"
                        variant="danger"
                        onClick={() => setDeleting(n)}
                      >
                        삭제
                      </Button>
                    </td>
                  </tr>
                ))}
              </AdminTable>
            ) : (
              <p>올린 공지가 없어요.</p>
            )}
            <PageControls page={page} hasNext={hasNext} change={setPage} />
          </>
        )}
      </AdminQuery>
    </div>
  );
}

/** 수정할 공지의 본문은 공개 상세 API로 읽어 온다(운영진 목록에는 본문이 없다) */
function NoticeEditor({
  target,
  onDone,
  onCancel,
}: {
  target: AdminNotice;
  onDone: (message: string) => void;
  onCancel: () => void;
}) {
  return (
    <AdminQuery load={() => noticeApi.detail(target.id)}>
      {(detail) => (
        <NoticeForm
          initial={{
            id: target.id,
            kind: target.kind,
            title: detail.title,
            body: detail.body,
          }}
          onDone={onDone}
          onCancel={onCancel}
        />
      )}
    </AdminQuery>
  );
}

/** 조치 이력. 읽기 전용이며 운영진 화면에서 고치거나 지울 수 없어요 */
export function HistorySection() {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(0);
  return (
    <div className="grid gap-4">
      <p className="m-0 text-13 text-muted">
        운영진·대상·행위·사유·시각과 주요 변경의 전후 상태가 남아요. 이력은
        수정하거나 삭제할 수 없어요.
      </p>
      <FilterBar
        fields={[
          {
            name: "targetType",
            label: "대상",
            type: "select",
            options: Object.entries(AUDIT_TARGET_LABEL).map(
              ([value, label]) => ({ value, label }),
            ),
          },
          {
            name: "actionType",
            label: "행위",
            type: "select",
            options: Object.entries(AUDIT_ACTION_LABEL).map(
              ([value, label]) => ({ value, label }),
            ),
          },
        ]}
        onApply={(v) => {
          setFilters(v);
          setPage(0);
        }}
      />
      <AdminQuery
        key={`${JSON.stringify(filters)}:${page}`}
        load={() => adminApi.auditLog(page, filters)}
      >
        {({ items, hasNext }) => (
          <>
            {items.length ? (
              <AdminTable
                headings={[
                  "시각",
                  "대상",
                  "행위",
                  "사유",
                  "처리자",
                  "변경 전후",
                ]}
              >
                {items.map((a: ModerationAction) => (
                  <tr key={a.id}>
                    <td>{dateTime(a.createdAt)}</td>
                    <td>{targetName(a.target)}</td>
                    <td>{actionName(a.type)}</td>
                    <td className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                      {a.reason}
                    </td>
                    <td>
                      {a.automatic
                        ? "자동"
                        : (a.actorName ?? a.actorId ?? "탈퇴한 운영진")}
                    </td>
                    <td>
                      <StateLines title="전" lines={describeState(a.before)} />
                      <StateLines title="후" lines={describeState(a.after)} />
                    </td>
                  </tr>
                ))}
              </AdminTable>
            ) : (
              <p>이 페이지에 조치 이력이 없어요.</p>
            )}
            <PageControls page={page} hasNext={hasNext} change={setPage} />
          </>
        )}
      </AdminQuery>
    </div>
  );
}
