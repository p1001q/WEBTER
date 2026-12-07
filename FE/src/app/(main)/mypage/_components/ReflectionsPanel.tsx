"use client";

import { useEffect, useId, useRef, useState } from "react";
import {
  reflectionApi,
  type ReflectionApi,
  type ReflectionEntry,
  type ReflectionPage,
  type ReflectionVisibility,
} from "@/api/real/reflectionApi";
import { toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Modal } from "@/components/ui/Modal";
import { Tabs } from "@/components/ui/Tabs";
import { markdownPlainText } from "@/domain/markdownText";
import { POLICY } from "@/domain/policy";
import { MarkdownEditor } from "@/components/ui/MarkdownEditor";
import { MarkdownViewer } from "@/components/ui/MarkdownViewer";
import { ReflectionWritePanel, VisibilityField } from "./ReflectionWritePanel";
import { reflectionServices } from "@/domain/maker";
import { inputClass, labelClass, selectClass } from "@/components/ui/field";
import { useWt } from "@/providers/context";

export function ReflectionsPanel({
  active = true,
  initialServiceId,
}: {
  active?: boolean;
  /** 서비스 상세에서 일지 작성으로 넘어온 경우 미리 선택할 서비스 */
  initialServiceId?: string;
}) {
  const wt = useWt();
  const [tab, setTab] = useState<"write" | "list">("write");
  const [revision, setRevision] = useState(0);
  const userId = wt.me!.id;
  const services = reflectionServices(wt.services, userId, wt.myTeams);
  return (
    <>
      <Tabs
        value={tab}
        onChange={setTab}
        items={[
          ["write", "작성"],
          ["list", "목록"],
        ]}
      />
      <div hidden={tab !== "write"}>
        <ReflectionWritePanel
          key={`${userId}|${revision}`}
          userId={userId}
          services={services}
          initialServiceId={initialServiceId}
          onSaved={() => {
            setRevision((n) => n + 1);
            setTab("list");
          }}
        />
      </div>
      <div hidden={tab !== "list"} className="pt-6">
        <ReflectionsHome
          key={userId}
          userId={userId}
          active={active && tab === "list"}
          refreshKey={revision}
          onWrite={() => setTab("write")}
        />
      </div>
    </>
  );
}

export function ReflectionsHome({
  userId,
  onWrite,
  active,
  refreshKey,
}: {
  userId: string;
  onWrite: () => void;
  active: boolean;
  refreshKey: number;
}) {
  const wt = useWt();
  const services = reflectionServices(wt.services, userId, wt.myTeams);
  const [api] = useState(() => reflectionApi(userId));
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState("");
  const [refresh, setRefresh] = useState(0);
  const key = `${page}|${filter}|${refresh}|${refreshKey}`;
  const [result, setResult] = useState<{
    key: string;
    data?: ReflectionPage;
    error?: string;
  }>();
  const [editor, setEditor] = useState<ReflectionEntry | "new" | null>(null);
  const [opening, setOpening] = useState<string | null>(null);
  const [openError, setOpenError] = useState("");
  const openingRun = useRef(0);
  useEffect(
    () => () => {
      openingRun.current++;
      setOpening(null);
    },
    [active],
  );
  useEffect(() => {
    if (!active) return;
    let alive = true;
    api.list(page, filter).then(
      (data) => {
        if (!alive) return;
        const last = Math.max(0, Math.ceil(data.total / data.size) - 1);
        if (page > last) setPage(last);
        else setResult({ key, data });
      },
      (error: unknown) => {
        if (alive) setResult({ key, error: toApiError(error).message });
      },
    );
    return () => {
      alive = false;
    };
  }, [active, api, page, filter, key]);
  const data = result?.key === key ? result.data : undefined;
  const error = result?.key === key ? result.error : undefined;
  return (
    <section className="max-w-[900px]" aria-label="내 개발 일지">
      <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-20 font-bold">개발 일지</h2>
          <p className="mt-1 text-13 text-muted">
            서비스를 만들며 배운 점과 다음 계획을 남겨보세요. 공개로 쓴 일지는
            서비스 상세의 제작 일지 탭에 보이고, 비공개 일지는 나만 볼 수
            있어요.
          </p>
        </div>
        <Button disabled={!services.length || !!opening} onClick={onWrite}>
          개발 일지 쓰기
        </Button>
      </div>
      {!services.length && (
        <p className="mb-4 text-13 text-muted">
          내가 등록한 서비스가 있으면 새 개발 일지를 작성할 수 있어요.
        </p>
      )}
      <label className="mb-5 flex max-w-[320px] flex-col gap-2 text-13 font-semibold">
        서비스별 보기
        <select
          className={selectClass}
          value={filter}
          onChange={(e) => {
            setFilter(e.target.value);
            setPage(0);
          }}
        >
          <option value="">전체 서비스</option>
          {services.map((service) => (
            <option key={service.id} value={service.id}>
              {service.name}
            </option>
          ))}
        </select>
      </label>
      {openError && (
        <p role="alert" className="mb-4 text-13 text-wine">
          {openError}
        </p>
      )}
      {error ? (
        <div role="alert">
          <p className="mb-3 text-wine">
            개발 일지를 불러오지 못했어요. {error}
          </p>
          <Button variant="ghost" onClick={() => setRefresh((n) => n + 1)}>
            다시 시도
          </Button>
        </div>
      ) : !data ? (
        <p role="status" className="py-10 text-muted">
          개발 일지를 불러오고 있어요…
        </p>
      ) : !data.total ? (
        <EmptyState
          icon="edit"
          title="아직 작성한 개발 일지가 없어요"
          desc="만든 서비스와 함께 나만의 개발 기록을 남겨보세요."
        />
      ) : (
        <>
          <ul className="m-0 list-none divide-y divide-border p-0">
            {data.items.map((note) => (
              <li key={note.id}>
                <button
                  type="button"
                  className="w-full rounded-md px-3 py-5 text-left hover:bg-light disabled:opacity-60"
                  disabled={!!opening}
                  onClick={async () => {
                    if (!active) return;
                    const run = ++openingRun.current;
                    setOpening(note.id);
                    setOpenError("");
                    try {
                      const loaded = await api.get(note.id);
                      if (openingRun.current === run) setEditor(loaded);
                    } catch (error) {
                      if (openingRun.current === run)
                        setOpenError(toApiError(error).message);
                    } finally {
                      if (openingRun.current === run) setOpening(null);
                    }
                  }}
                >
                  <span className="text-12 text-muted">
                    {note.serviceName}
                    {note.serviceId == null && " · 삭제된 서비스"} ·{" "}
                    {note.visibility === "PUBLIC" ? "공개" : "비공개"}
                  </span>
                  <h3 className="mt-1 text-17 font-bold">
                    {opening === note.id ? "불러오는 중…" : note.title}
                  </h3>
                  <p className="mt-2 line-clamp-2 text-14 whitespace-pre-line text-text-2">
                    {markdownPlainText(note.excerpt)}
                  </p>
                  <span className="mt-3 block text-12 text-muted">
                    {new Date(note.updatedAt).toLocaleDateString("ko-KR")} 수정
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {data.total > data.size && (
            <nav
              className="mt-6 flex justify-center gap-4"
              aria-label="개발 일지 페이지"
            >
              <Button
                variant="ghost"
                size="sm"
                disabled={page === 0}
                onClick={() => setPage(page - 1)}
              >
                이전
              </Button>
              <span className="self-center text-13 text-muted">
                {page + 1} / {Math.ceil(data.total / data.size)}
              </span>
              <Button
                variant="ghost"
                size="sm"
                disabled={(page + 1) * data.size >= data.total}
                onClick={() => setPage(page + 1)}
              >
                다음
              </Button>
            </nav>
          )}
        </>
      )}
      {editor && (
        <ReflectionModal
          key={editor === "new" ? "new" : editor.id}
          api={api}
          note={editor === "new" ? null : editor}
          services={services.map(({ id, name, team }) => ({
            id,
            name,
            team: !!team,
          }))}
          onClose={() => setEditor(null)}
          onDone={() => {
            setEditor(null);
            setPage(0);
            setRefresh((n) => n + 1);
          }}
        />
      )}
    </section>
  );
}

export function ReflectionModal({
  api,
  note,
  services,
  onClose,
  onDone,
}: {
  api: ReflectionApi;
  note: ReflectionEntry | null;
  services: { id: string; name: string; team?: boolean }[];
  onClose: () => void;
  onDone: () => void;
}) {
  const heading = useId();
  const [editing, setEditing] = useState(!note);
  const [serviceId, setService] = useState(
    note?.serviceId ?? (note ? "" : (services[0]?.id ?? "")),
  );
  const [title, setTitle] = useState(note?.title ?? "");
  const [body, setBody] = useState(note?.body ?? "");
  const [visibility, setVisibility] = useState<ReflectionVisibility | "">(
    note?.visibility ?? "",
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [baseNote, setBaseNote] = useState(note);
  const [conflict, setConflict] = useState(false);
  const [latest, setLatest] = useState<ReflectionEntry | null>(null);
  const [confirm, setConfirm] = useState<"discard" | "delete" | null>(null);
  const dirty =
    editing &&
    (title !== (note?.title ?? "") ||
      body !== (note?.body ?? "") ||
      visibility !== (note?.visibility ?? "") ||
      serviceId !== (note?.serviceId ?? (note ? "" : (services[0]?.id ?? ""))));
  useEffect(() => {
    if (!dirty) return;
    const leave = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", leave);
    return () => window.removeEventListener("beforeunload", leave);
  }, [dirty]);
  const close = () => {
    if (confirm) setConfirm(null);
    else if (dirty) setConfirm("discard");
    else onClose();
  };
  const save = async () => {
    if (
      busy ||
      conflict ||
      !title.trim() ||
      !body.trim() ||
      !visibility ||
      body.length > POLICY.reflectionBodyMax ||
      (!note && !serviceId)
    )
      return;
    setBusy(true);
    setError("");
    try {
      await api.save(
        baseNote,
        { serviceId: serviceId || null, title, body, visibility },
        services.find((s) => s.id === serviceId)?.name ??
          note?.serviceName ??
          "",
      );
      onDone();
    } catch (error) {
      const failure = toApiError(error);
      setError(failure.message);
      if (failure.code === "REFLECTION_409_01" && note) {
        setConflict(true);
        try {
          setLatest(await api.get(note.id));
        } catch (reloadError) {
          setError(
            `최신 개발 일지를 불러오지 못했어요. ${toApiError(reloadError).message}`,
          );
        }
      }
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal width={760} labelledBy={heading} onClose={close} locked={busy}>
      <h3 id={heading}>
        {confirm === "discard"
          ? "변경 내용을 저장하지 않고 닫을까요?"
          : confirm === "delete"
            ? "이 개발 일지를 삭제할까요?"
            : editing
              ? note
                ? "개발 일지 수정"
                : "개발 일지 쓰기"
              : note?.title}
      </h3>
      {confirm ? (
        <>
          <p>
            {confirm === "discard"
              ? "저장하지 않은 변경 내용은 사라져요."
              : "삭제한 개발 일지는 복구할 수 없어요."}
          </p>
          {error && (
            <p className="mt-3 text-wine!" role="alert">
              {error}
            </p>
          )}
          <div className="mt-6 flex justify-end gap-2">
            <Button
              variant="ghost"
              disabled={busy}
              onClick={() => setConfirm(null)}
            >
              취소
            </Button>
            <Button
              variant={confirm === "delete" ? "danger" : "primary"}
              disabled={busy}
              onClick={async () => {
                if (confirm === "discard") {
                  onClose();
                  return;
                }
                if (!note) return;
                setBusy(true);
                setError("");
                try {
                  await api.remove(baseNote ?? note);
                  onDone();
                } catch (error) {
                  setError(toApiError(error).message);
                } finally {
                  setBusy(false);
                }
              }}
            >
              {busy
                ? "처리 중…"
                : confirm === "discard"
                  ? "저장하지 않고 닫기"
                  : "삭제"}
            </Button>
          </div>
        </>
      ) : editing ? (
        <div className="mt-5 flex flex-col gap-5" aria-busy={busy}>
          <p className="text-13! text-muted!">
            선택한 서비스에 연결돼요. 공개 여부에 따라 서비스 상세의 제작 일지
            탭에 보여요.
          </p>
          <label className={`${labelClass} flex-col! items-stretch!`}>
            서비스
            <select
              className={selectClass}
              value={serviceId}
              disabled={busy}
              onChange={(e) => setService(e.target.value)}
            >
              <option value="" disabled={!!services.length}>
                {note?.serviceId == null && note
                  ? `${note.serviceName} (삭제된 서비스)`
                  : "서비스 선택"}
              </option>
              {note?.serviceId &&
                !services.some((s) => s.id === note.serviceId) && (
                  <option value={note.serviceId}>
                    {note.serviceName} (이전 서비스)
                  </option>
                )}
              {services.map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name}
                </option>
              ))}
            </select>
          </label>
          <label className={`${labelClass} flex-col! items-stretch!`}>
            제목
            <input
              className={inputClass}
              maxLength={100}
              value={title}
              disabled={busy}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="이번에 배우고 느낀 점은 무엇인가요?"
            />
          </label>
          <MarkdownEditor value={body} disabled={busy} onChange={setBody} />
          <VisibilityField
            value={visibility}
            onChange={setVisibility}
            disabled={busy}
            teamService={!!services.find((s) => s.id === serviceId)?.team}
          />
          {error && (
            <p className="text-wine!" role="alert">
              저장하지 못했어요. {error}
            </p>
          )}
          {conflict && (
            <section
              aria-label="최신 개발 일지 확인"
              className="rounded-md border border-border bg-light p-4"
            >
              <p className="text-13!">
                작성 중인 입력은 유지했어요. 최신 내용을 확인한 뒤 다시 저장해
                주세요.
              </p>
              {latest ? (
                <>
                  <h4 className="mt-3 font-bold">{latest.title}</h4>
                  <div className="mt-2 max-h-60 overflow-auto rounded-sm bg-card p-3">
                    <MarkdownViewer>{latest.body}</MarkdownViewer>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    className="mt-3"
                    onClick={() => {
                      setBaseNote(latest);
                      setLatest(null);
                      setConflict(false);
                      setError("");
                    }}
                  >
                    최신 내용 확인했어요
                  </Button>
                </>
              ) : (
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={busy}
                  onClick={async () => {
                    if (!note) return;
                    setBusy(true);
                    try {
                      setLatest(await api.get(note.id));
                    } catch (reloadError) {
                      setError(toApiError(reloadError).message);
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  최신 내용 다시 조회
                </Button>
              )}
            </section>
          )}
          <div className="flex justify-end gap-2">
            <Button variant="ghost" disabled={busy} onClick={close}>
              취소
            </Button>
            <Button
              disabled={
                busy ||
                conflict ||
                !title.trim() ||
                !body.trim() ||
                !visibility ||
                body.length > POLICY.reflectionBodyMax ||
                (!note && !serviceId)
              }
              onClick={() => {
                void save();
              }}
            >
              {busy ? "저장 중…" : "개발 일지 저장"}
            </Button>
          </div>
        </div>
      ) : (
        <>
          {/* 상단(서비스·날짜·공개 상태)을 누르면 수정으로 들어간다 */}
          <button
            type="button"
            className="mt-2 block w-full rounded-md border border-border bg-light px-4 py-3 text-left hover:border-border-strong"
            aria-label="개발 일지 수정하기"
            onClick={() => setEditing(true)}
          >
            <span className="block text-13 text-muted">
              <b className="text-ink">{note?.serviceName}</b>
              {note?.serviceId == null && " · 삭제된 서비스"} ·{" "}
              {note?.visibility === "PUBLIC" ? "공개" : "나만 보기"}
            </span>
            {note && (
              <span className="mt-1 flex flex-wrap items-baseline gap-x-3 text-muted">
                <time
                  dateTime={note.createdAt}
                  className="text-17 font-bold text-ink"
                >
                  {new Date(note.createdAt).toLocaleDateString("ko-KR", {
                    year: "numeric",
                    month: "long",
                    day: "numeric",
                  })}
                </time>
                {note.updatedAt.slice(0, 10) !==
                  note.createdAt.slice(0, 10) && (
                  <span className="text-12">
                    {new Date(note.updatedAt).toLocaleDateString("ko-KR")} 수정
                  </span>
                )}
                <span className="ml-auto text-12">눌러서 수정</span>
              </span>
            )}
          </button>
          <div className="mt-6">
            <MarkdownViewer>{note?.body ?? ""}</MarkdownViewer>
          </div>
          <div className="mt-6 flex justify-between gap-2">
            <Button variant="text" onClick={() => setConfirm("delete")}>
              삭제
            </Button>
            <div className="flex gap-2">
              <Button variant="ghost" onClick={onClose}>
                닫기
              </Button>
              <Button onClick={() => setEditing(true)}>수정</Button>
            </div>
          </div>
        </>
      )}
    </Modal>
  );
}
