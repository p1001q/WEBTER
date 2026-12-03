"use client";

import { useEffect, useId, useState } from "react";
import { folderApi } from "@/api/folders";
import type {
  CopyPreview,
  Folder,
  FolderImpact,
  FolderItem,
} from "@/api/folderTypes";
import { FOLDER_LIMITS } from "@/api/folderTypes";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import {
  checkClass,
  counterClass,
  fieldClass,
  inputClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import {
  modalActionButton,
  modalActionsClass,
} from "@/components/modals/modalStyles";
import { failureText, toApiError } from "@/api/errors";
import { useWt } from "@/providers/context";
import { flatFolders, height, subtreeIds } from "./folderTree";

/** 폴더 이름 입력(만들기·이름 바꾸기). 실패하면 열어 둔 채 사유를 보여 준다 */
export function FolderNameModal({
  title,
  initial,
  onSubmit,
  onClose,
}: {
  title: string;
  initial: string;
  onSubmit: (name: string) => Promise<void>;
  onClose: () => void;
}) {
  const id = useId();
  const wt = useWt();
  const [name, setName] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const trimmed = name.trim();
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy}>
      <h3 id={id}>{title}</h3>
      <form
        className="mt-3 flex flex-col gap-2"
        onSubmit={async (e) => {
          e.preventDefault();
          if (!trimmed || busy) return;
          setBusy(true);
          try {
            await onSubmit(trimmed);
            onClose();
          } catch (err) {
            const ae = toApiError(err);
            setError(
              ae.kind === "rule" ? ae.message : failureText("저장하지", ae),
            );
            wt.toast(failureText("폴더를 저장하지", ae), { err: true });
          } finally {
            setBusy(false);
          }
        }}
      >
        <label className={labelClass} htmlFor={`${id}-n`}>
          폴더 이름
          <span className={counterClass}>
            {name.length}/{FOLDER_LIMITS.name}
          </span>
        </label>
        <input
          id={`${id}-n`}
          className={inputClass}
          maxLength={FOLDER_LIMITS.name}
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            setError(null);
          }}
        />
        {error && <FieldMessage state="err">{error}</FieldMessage>}
        <div className={modalActionsClass}>
          <Button
            variant="ghost"
            className={modalActionButton}
            disabled={busy}
            onClick={onClose}
          >
            취소
          </Button>
          <Button
            type="submit"
            className={modalActionButton}
            disabled={busy || !trimmed}
          >
            {busy ? "저장 중…" : "저장"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

/** 폴더를 다른 폴더(또는 최상위)로 옮긴다. 자기·하위로 옮기기와 3단계 초과 위치는 고를 수 없다 */
export function FolderMoveModal({
  folder,
  folders,
  onMove,
  onClose,
}: {
  folder: Folder;
  folders: Folder[];
  onMove: (parentId: string | null) => Promise<void>;
  onClose: () => void;
}) {
  const id = useId();
  const wt = useWt();
  const blocked = subtreeIds(folder);
  const h = height(folder);
  const options = flatFolders(folders).filter(
    (f) =>
      !blocked.has(f.folder.id) && f.folder.depth + h <= FOLDER_LIMITS.depth,
  );
  const [target, setTarget] = useState<string>("");
  const [busy, setBusy] = useState(false);
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy}>
      <h3 id={id}>“{folder.name}” 옮기기</h3>
      <div className={`${fieldClass} mt-3`}>
        <label className={labelClass} htmlFor={`${id}-t`}>
          옮길 위치
        </label>
        <select
          id={`${id}-t`}
          className={selectClass}
          value={target}
          onChange={(e) => setTarget(e.target.value)}
        >
          <option value="">최상위</option>
          {options.map((o) => (
            <option key={o.folder.id} value={o.folder.id}>
              {o.path}
            </option>
          ))}
        </select>
      </div>
      <div className={modalActionsClass}>
        <Button
          variant="ghost"
          className={modalActionButton}
          disabled={busy}
          onClick={onClose}
        >
          취소
        </Button>
        <Button
          className={modalActionButton}
          disabled={busy}
          onClick={async () => {
            setBusy(true);
            try {
              await onMove(target || null);
              onClose();
            } catch (e) {
              wt.toast(failureText("폴더를 옮기지", toApiError(e)), {
                err: true,
              });
            } finally {
              setBusy(false);
            }
          }}
        >
          {busy ? "옮기는 중…" : "옮기기"}
        </Button>
      </div>
    </Modal>
  );
}

/** 폴더 삭제 확인. 하위 폴더와 분류 연결만 지워지고 서비스 저장은 그대로라는 점을 알린다 */
export function FolderDeleteModal({
  folder,
  onDelete,
  onClose,
}: {
  folder: Folder;
  onDelete: () => Promise<void>;
  onClose: () => void;
}) {
  const id = useId();
  const wt = useWt();
  const [impact, setImpact] = useState<FolderImpact | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let alive = true;
    folderApi
      ?.impact(folder.id)
      .then((v) => alive && setImpact(v))
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, [folder.id]);
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy}>
      <h3 id={id}>“{folder.name}” 폴더를 삭제할까요?</h3>
      <p className="mt-2 mb-0 text-14 text-text-2">
        {impact
          ? `하위 폴더 ${impact.descendantFolderCount}개와 폴더 분류 ${impact.serviceLinkCount}건이 삭제돼요. `
          : "하위 폴더와 폴더 분류가 함께 삭제돼요. "}
        저장한 서비스는 그대로 남아요.
      </p>
      <div className={modalActionsClass}>
        <Button
          variant="ghost"
          className={modalActionButton}
          disabled={busy}
          onClick={onClose}
        >
          취소
        </Button>
        <Button
          variant="danger"
          className={modalActionButton}
          disabled={busy}
          onClick={async () => {
            setBusy(true);
            try {
              await onDelete();
              onClose();
            } catch (e) {
              wt.toast(failureText("폴더를 삭제하지", toApiError(e)), {
                err: true,
              });
            } finally {
              setBusy(false);
            }
          }}
        >
          {busy ? "삭제 중…" : "삭제"}
        </Button>
      </div>
    </Modal>
  );
}

/** 저장한 서비스가 들어갈 폴더를 정한다(여러 폴더 가능, 모두 해제하면 미분류) */
export function FolderAssignModal({
  item,
  folders,
  onAssign,
  onClose,
}: {
  item: FolderItem;
  folders: Folder[];
  onAssign: (folderIds: string[]) => Promise<void>;
  onClose: () => void;
}) {
  const id = useId();
  const wt = useWt();
  const [picked, setPicked] = useState(() => new Set(item.folderIds));
  const [busy, setBusy] = useState(false);
  const list = flatFolders(folders);
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy}>
      <h3 id={id}>폴더 지정</h3>
      <p className="mt-1 mb-0 truncate text-13 text-muted">{item.name}</p>
      {list.length ? (
        <ul className="mt-3 mb-0 flex max-h-[320px] list-none flex-col gap-2 overflow-y-auto p-0">
          {list.map(({ folder, path }) => (
            <li key={folder.id}>
              <label className={checkClass}>
                <input
                  type="checkbox"
                  checked={picked.has(folder.id)}
                  onChange={(e) => {
                    const next = new Set(picked);
                    if (e.target.checked) next.add(folder.id);
                    else next.delete(folder.id);
                    setPicked(next);
                  }}
                />
                {path}
              </label>
            </li>
          ))}
        </ul>
      ) : (
        <Note className="mt-3">먼저 폴더를 만들어 주세요.</Note>
      )}
      <p className="mt-3 mb-0 text-12 text-muted">
        같은 서비스를 여러 폴더에 둘 수 있어요. 폴더에 둬도 저장 수는 늘지
        않아요.
      </p>
      <div className={modalActionsClass}>
        <Button
          variant="ghost"
          className={modalActionButton}
          disabled={busy}
          onClick={onClose}
        >
          취소
        </Button>
        <Button
          className={modalActionButton}
          disabled={busy || !list.length}
          onClick={async () => {
            setBusy(true);
            try {
              await onAssign([...picked]);
              onClose();
            } catch (e) {
              wt.toast(failureText("폴더를 지정하지", toApiError(e)), {
                err: true,
              });
            } finally {
              setBusy(false);
            }
          }}
        >
          {busy ? "저장 중…" : "저장"}
        </Button>
      </div>
    </Modal>
  );
}

const VIOLATION_TEXT: Record<string, (p: CopyPreview) => string> = {
  COLLECTION_LIMIT: (p) =>
    `개인 컬렉션은 ${p.personalCollectionLimit}개까지 만들 수 있어요(지금 ${p.personalCollectionCount}개). 컬렉션을 정리한 뒤 다시 시도해 주세요.`,
  ITEM_LIMIT: (p) =>
    `컬렉션 하나에는 서비스를 ${p.itemLimit}개까지 담을 수 있어요(복사 대상 ${p.includedServiceCount}개). 폴더를 나눠 복사해 주세요.`,
  NODE_LIMIT: (p) =>
    `컬렉션 분류는 ${p.nodeLimit}개까지예요(복사 대상 ${p.nodeCount}개). 하위 폴더를 줄이거나 나눠 복사해 주세요.`,
  DEPTH_LIMIT: () => "컬렉션은 최대 3단계까지예요.",
};

/** 선택한 폴더와 하위 폴더를 개인 컬렉션으로 복사한다. 한도를 넘으면 만들기 전에 안내한다 */
export function FolderCopyModal({
  folder,
  onClose,
  onCopied,
}: {
  folder: Folder;
  onClose: () => void;
  onCopied: (collectionId: string) => void;
}) {
  const id = useId();
  const wt = useWt();
  const [preview, setPreview] = useState<CopyPreview | null>(null);
  const [loadError, setLoadError] = useState(false);
  const [title, setTitle] = useState(folder.name);
  const [summary, setSummary] = useState("");
  const [description, setDescription] = useState("");
  const [visibility, setVisibility] = useState<"PUBLIC" | "PRIVATE">("PRIVATE");
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let alive = true;
    folderApi
      ?.copyPreview(folder.id)
      .then((v) => alive && setPreview(v))
      .catch(() => alive && setLoadError(true));
    return () => {
      alive = false;
    };
  }, [folder.id]);
  const canPublish = (preview?.includedServiceCount ?? 0) > 0;
  const valid = title.trim() && summary.trim() && preview?.canCopy;
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy} width={520}>
      <h3 id={id}>“{folder.name}”를 컬렉션으로 복사</h3>
      <p className="mt-1 mb-0 text-13 text-muted">
        폴더 구조와 순서를 유지해 새 개인 컬렉션을 만들어요. 복사한 뒤에는
        폴더와 컬렉션이 서로 영향을 주지 않아요.
      </p>
      {loadError && (
        <Note tone="wine" role="alert" className="mt-3">
          복사 정보를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.
        </Note>
      )}
      {preview && (
        <div className="mt-3 flex flex-col gap-2">
          <Note>
            담기는 서비스 {preview.includedServiceCount}개 · 분류{" "}
            {preview.nodeCount}개
            {preview.duplicateCount > 0 &&
              ` · 중복 ${preview.duplicateCount}개는 처음 위치에만 담겨요`}
          </Note>
          {preview.excludedPrivateCount > 0 && (
            <Note tone="butter">
              비공개 서비스 {preview.excludedPrivateCount}개는 복사에서
              제외돼요.
            </Note>
          )}
          {preview.violations.map((v) => (
            <Note key={v} tone="wine" role="alert">
              {VIOLATION_TEXT[v]?.(preview) ?? "컬렉션 한도를 넘어요."}
            </Note>
          ))}
        </div>
      )}
      <form
        className="mt-3 flex flex-col gap-3"
        onSubmit={async (e) => {
          e.preventDefault();
          if (!valid || busy || !folderApi) return;
          setBusy(true);
          try {
            const r = await folderApi.copyToCollection(folder.id, {
              title: title.trim(),
              summary: summary.trim(),
              description: description.trim(),
              visibility: canPublish ? visibility : "PRIVATE",
            });
            onCopied(r.collection.id);
            onClose();
          } catch (err) {
            const ae = toApiError(err);
            wt.toast(
              ae.kind === "rule" ? ae.message : failureText("복사하지", ae),
              { err: true },
            );
          } finally {
            setBusy(false);
          }
        }}
      >
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={`${id}-t`}>
            컬렉션 제목
            <span className={counterClass}>{title.length}/50</span>
          </label>
          <input
            id={`${id}-t`}
            className={inputClass}
            maxLength={50}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </div>
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={`${id}-s`}>
            한 줄 소개
            <span className={counterClass}>{summary.length}/100</span>
          </label>
          <input
            id={`${id}-s`}
            className={inputClass}
            maxLength={100}
            value={summary}
            onChange={(e) => setSummary(e.target.value)}
          />
        </div>
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={`${id}-d`}>
            상세 설명(선택)
          </label>
          <textarea
            id={`${id}-d`}
            className={textareaClass}
            maxLength={3000}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </div>
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={`${id}-v`}>
            공개 설정
          </label>
          <select
            id={`${id}-v`}
            className={selectClass}
            value={canPublish ? visibility : "PRIVATE"}
            onChange={(e) =>
              setVisibility(e.target.value === "PUBLIC" ? "PUBLIC" : "PRIVATE")
            }
          >
            <option value="PRIVATE">비공개</option>
            <option value="PUBLIC" disabled={!canPublish}>
              공개
            </option>
          </select>
          {!canPublish && preview && (
            <p className="m-0 text-12 text-muted">
              처음 공개하려면 서비스가 1개 이상 담겨야 해요.
            </p>
          )}
        </div>
        <div className={modalActionsClass}>
          <Button
            variant="ghost"
            className={modalActionButton}
            disabled={busy}
            onClick={onClose}
          >
            취소
          </Button>
          <Button
            type="submit"
            className={modalActionButton}
            disabled={busy || !valid}
          >
            {busy ? "복사 중…" : "컬렉션으로 복사"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
