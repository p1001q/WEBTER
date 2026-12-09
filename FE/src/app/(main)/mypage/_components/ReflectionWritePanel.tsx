"use client";

import { useEffect, useMemo, useState } from "react";
import {
  reflectionApi,
  type ReflectionVisibility,
} from "@/api/real/reflectionApi";
import type { Service } from "@/api/types";
import { toApiError } from "@/api/errors";
import { Icon } from "@/components/ui/Icon";
import { Button } from "@/components/ui/Button";
import { POLICY } from "@/domain/policy";
import { MarkdownEditor } from "@/components/ui/MarkdownEditor";
import { ServiceMiniCard } from "@/components/service/ServiceMiniCard";
import { inputClass, labelClass, selectClass } from "@/components/ui/field";
import {
  clearDraft,
  draftTimeText,
  readDraft,
  writeDraft,
} from "@/lib/localDraft";

/** 입력이 멈춘 뒤 자동 임시저장까지 기다리는 시간(ms) */
const AUTOSAVE_MS = 1200;

interface DraftData {
  serviceId: string;
  title: string;
  body: string;
  visibility: ReflectionVisibility | "";
}

/** 공개 여부 선택. 기본값 없이 작성 때마다 직접 고른다 */
export function VisibilityField({
  value,
  onChange,
  disabled,
  teamService,
}: {
  value: ReflectionVisibility | "";
  onChange: (v: ReflectionVisibility) => void;
  disabled?: boolean;
  teamService?: boolean;
}) {
  const options: [ReflectionVisibility, string, string][] = [
    [
      "PUBLIC",
      "공개",
      "서비스 상세의 ‘제작 일지’ 탭에서 누구나 읽을 수 있어요.",
    ],
    [
      "PRIVATE",
      "비공개",
      teamService
        ? "작성자와 팀 소유자·관리자만 볼 수 있어요."
        : "나만 볼 수 있어요.",
    ],
  ];
  return (
    <fieldset className="m-0 min-w-0 border-0 p-0" disabled={disabled}>
      <legend className={`${labelClass} mb-2`}>공개 여부</legend>
      <div className="grid grid-cols-2 gap-2 @max-[560px]/app:grid-cols-1">
        {options.map(([v, label, desc]) => (
          <label
            key={v}
            className="flex cursor-pointer items-start gap-2.5 rounded-md border border-border bg-card p-3 has-[:checked]:border-ink has-[:checked]:bg-light"
          >
            <input
              type="radio"
              name="reflection-visibility"
              className="mt-1"
              checked={value === v}
              onChange={() => onChange(v)}
            />
            <span>
              <b className="flex items-center gap-1.5 text-14">
                <Icon name={v === "PUBLIC" ? "unlock" : "lock"} size={14} />
                {label}
              </b>
              <span className="text-12 text-muted">{desc}</span>
            </span>
          </label>
        ))}
      </div>
      {!value && (
        <p className="mt-1.5 mb-0 text-12 text-muted">
          저장하기 전에 공개 여부를 골라 주세요.
        </p>
      )}
    </fieldset>
  );
}

export function ReflectionWritePanel({
  userId,
  services,
  initialServiceId,
  onSaved,
}: {
  userId: string;
  services: Service[];
  /** 서비스 상세에서 넘어온 경우 미리 선택할 서비스 */
  initialServiceId?: string;
  onSaved: () => void;
}) {
  const [api] = useState(() => reflectionApi(userId));
  const draftKey = `webter:reflection-draft:${userId}`;
  const preselect =
    initialServiceId && services.some((s) => s.id === initialServiceId)
      ? initialServiceId
      : "";
  // 이 브라우저에 임시저장한 글이 있으면 처음부터 이어 쓸 수 있게 채운다(서비스 상세에서 다른 서비스를 골라 온 경우는 불러오기 버튼으로 둔다)
  const [start] = useState(() => {
    const stored =
      typeof window === "undefined" ? null : readDraft<DraftData>(draftKey);
    const auto =
      !!stored && (!preselect || stored.data.serviceId === preselect);
    const d = auto ? stored.data : null;
    const keep =
      d && services.some((s) => s.id === d.serviceId) ? d.serviceId : "";
    return { stored, auto, d, service: preselect || keep };
  });
  const [serviceId, setService] = useState(start.service);
  const [picking, setPicking] = useState(false);
  const [title, setTitle] = useState(start.d?.title ?? "");
  const [body, setBody] = useState(start.d?.body ?? "");
  const [visibility, setVisibility] = useState<ReflectionVisibility | "">(
    start.d?.visibility ?? "",
  );
  const [editorKey, setEditorKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [draft, setDraft] = useState<{
    savedAt: string;
    data: DraftData;
  } | null>(start.stored);
  const [draftNote, setDraftNote] = useState<
    { kind: "saved"; at: string } | { kind: "failed" } | null
  >(
    start.auto && start.stored
      ? { kind: "saved", at: start.stored.savedAt }
      : null,
  );
  const [saved, setSaved] = useState(
    start.d
      ? JSON.stringify({
          serviceId: start.service,
          title: start.d.title,
          body: start.d.body,
          visibility: start.d.visibility,
        })
      : "",
  );
  const snapshot = JSON.stringify({ serviceId, title, body, visibility });
  const dirty = (!!title || !!body) && snapshot !== saved;
  const selected = useMemo(
    () => services.find((s) => s.id === serviceId),
    [services, serviceId],
  );

  const apply = (data: DraftData) => {
    const keep = services.some((s) => s.id === data.serviceId)
      ? data.serviceId
      : "";
    setService(preselect || keep);
    setTitle(data.title);
    setBody(data.body);
    setVisibility(data.visibility);
    setEditorKey((n) => n + 1);
    setSaved(
      JSON.stringify({
        serviceId: preselect || keep,
        title: data.title,
        body: data.body,
        visibility: data.visibility,
      }),
    );
  };
  useEffect(() => {
    if (!dirty) return;
    const leave = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", leave);
    return () => window.removeEventListener("beforeunload", leave);
  }, [dirty]);

  // 입력을 멈추고 잠깐 지나면 자동으로 임시저장한다(서비스 등록 화면처럼). 저장 중이거나 바뀐 내용이 없으면 하지 않는다
  useEffect(() => {
    if (busy || !dirty) return;
    const timer = window.setTimeout(() => {
      const at = writeDraft<DraftData>(draftKey, {
        serviceId,
        title,
        body,
        visibility,
      });
      if (at) {
        setDraft({
          savedAt: at,
          data: { serviceId, title, body, visibility },
        });
        setDraftNote({ kind: "saved", at });
        setSaved(snapshot);
      } else setDraftNote({ kind: "failed" });
    }, AUTOSAVE_MS);
    return () => window.clearTimeout(timer);
  }, [busy, dirty, snapshot, draftKey, serviceId, title, body, visibility]);

  const saveDraft = () => {
    const at = writeDraft<DraftData>(draftKey, {
      serviceId,
      title,
      body,
      visibility,
    });
    if (at) {
      setDraft({ savedAt: at, data: { serviceId, title, body, visibility } });
      setDraftNote({ kind: "saved", at });
      setSaved(snapshot);
    } else {
      setDraftNote({ kind: "failed" });
    }
  };
  const canSave =
    !busy &&
    !!serviceId &&
    !!visibility &&
    !!title.trim() &&
    !!body.trim() &&
    body.length <= POLICY.reflectionBodyMax;
  return (
    <div className="max-w-[1100px] py-6" aria-label="개발 일지 작성">
      {draft && draftNote === null && (
        <div
          className="mb-5 flex flex-wrap items-center gap-3 rounded-md border border-border bg-light px-4 py-3 text-13"
          role="status"
        >
          <span>
            {draftTimeText(draft.savedAt)}에 임시저장한 글이 있어요. 이
            브라우저에만 저장돼요.
          </span>
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              apply(draft.data);
              setDraftNote({ kind: "saved", at: draft.savedAt });
            }}
          >
            불러오기
          </Button>
          <Button
            variant="text"
            size="sm"
            onClick={() => {
              clearDraft(draftKey);
              setDraft(null);
            }}
          >
            삭제
          </Button>
        </div>
      )}
      <div className="flex flex-col gap-5" aria-busy={busy}>
        <div className="grid max-w-[560px] gap-1.5">
          <span className={labelClass}>서비스 선택</span>
          {selected && !picking ? (
            <button
              type="button"
              disabled={busy}
              aria-label="서비스 다시 고르기"
              onClick={() => setPicking(true)}
              className="w-full cursor-pointer rounded-md border-0 bg-transparent p-0 text-left"
            >
              <ServiceMiniCard s={selected} />
            </button>
          ) : (
            <select
              className={`${selectClass} bg-card!`}
              value={serviceId}
              disabled={busy}
              onChange={(event) => {
                setService(event.target.value);
                setPicking(false);
              }}
            >
              <option value="">어떤 서비스에 대한 개발 일지인가요?</option>
              {services.map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name}
                  {service.team ? ` (팀 · ${service.team.name})` : ""}
                </option>
              ))}
            </select>
          )}
          {selected && !picking && (
            <span className="text-12 text-muted">
              누르면 다른 서비스로 바꿀 수 있어요
            </span>
          )}
        </div>
        {!services.length && (
          <p className="text-13 text-muted">
            내가 등록한 서비스가 있거나 팀 소유자·관리자로 속한 팀의 서비스가
            있어야 개발 일지를 저장할 수 있어요.
          </p>
        )}
        <label className={`${labelClass} flex-col! items-stretch!`}>
          제목
          <input
            className={`${inputClass} bg-card!`}
            maxLength={100}
            value={title}
            disabled={busy}
            onChange={(event) => setTitle(event.target.value)}
            placeholder="이번에 배우고 느낀 점은 무엇인가요?"
          />
        </label>
        <MarkdownEditor
          value={body}
          onChange={setBody}
          disabled={busy}
          resetKey={editorKey}
          placeholder={
            "/ 를 입력하면 제목·목록·표 등을 고를 수 있어요.\n\n서비스를 만들며 배운 점과 다음 계획을 남겨 보세요.\n공개로 쓴 일지는 서비스 상세의 제작 일지 탭에 보이고, 비공개 일지는 나만 볼 수 있어요."
          }
        />
        <VisibilityField
          value={visibility}
          onChange={setVisibility}
          disabled={busy}
          teamService={!!selected?.team}
        />
        {error && (
          <p role="alert" className="text-13 text-wine">
            저장하지 못했어요. {error}
          </p>
        )}
        {draftNote?.kind === "failed" && (
          <p role="alert" className="text-13 text-wine">
            이 브라우저에서는 임시저장하지 못했어요. 저장 공간을 쓸 수 없는
            상태일 수 있어요.
          </p>
        )}
        <div className="flex flex-wrap items-center justify-end gap-3">
          {draftNote?.kind === "saved" && (
            <span className="text-12 text-muted" role="status">
              {draftTimeText(draftNote.at)}에 임시저장했어요 · 입력하면 자동으로
              저장돼요
            </span>
          )}
          <Button
            variant="ghost"
            disabled={busy || (!title && !body && !serviceId && !visibility)}
            onClick={saveDraft}
          >
            임시저장
          </Button>
          <Button
            disabled={!canSave}
            onClick={async () => {
              if (busy || !visibility) return;
              setBusy(true);
              setError("");
              try {
                await api.save(
                  null,
                  { serviceId, title, body, visibility },
                  selected?.name ?? "",
                );
                clearDraft(draftKey);
                setSaved(snapshot);
                onSaved();
              } catch (error) {
                setError(toApiError(error).message);
              } finally {
                setBusy(false);
              }
            }}
          >
            {busy ? "저장 중…" : "개발 일지 저장"}
          </Button>
        </div>
      </div>
    </div>
  );
}
