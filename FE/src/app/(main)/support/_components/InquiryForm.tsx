"use client";

import { useEffect, useRef, useState } from "react";
import {
  inquiryApi,
  type AttachmentInfo,
  type InquiryDetail,
  type InquiryInput,
  type InquiryKind,
} from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { INQUIRY_KIND_LABEL } from "@/domain/community";

const KINDS = Object.keys(INQUIRY_KIND_LABEL) as InquiryKind[];
const MAX_FILES = 3;

interface Staged extends AttachmentInfo {
  /** 방금 올린 파일의 미리보기(이미 올라간 첨부는 없다) */
  preview?: string;
}

/**
 * 비공개 운영 문의 작성·수정 폼. 첨부 이미지는 고르는 즉시 비공개 경로에 올리고(최대 3장) 문의를 낼 때 연결한다.
 * 이메일 문의는 없다.
 */
export function InquiryForm({
  initial,
  onSaved,
  onCancel,
}: {
  initial?: InquiryDetail;
  onSaved: (saved: InquiryDetail) => void;
  onCancel?: () => void;
}) {
  const [kind, setKind] = useState<InquiryKind>(initial?.kind ?? "OTHER");
  const [title, setTitle] = useState(initial?.title ?? "");
  const [body, setBody] = useState(initial?.body ?? "");
  const [files, setFiles] = useState<Staged[]>(initial?.attachments ?? []);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const previews = useRef<string[]>([]);
  useEffect(
    () => () => previews.current.forEach((url) => URL.revokeObjectURL(url)),
    [],
  );

  const add = async (list: FileList | null) => {
    if (!list) return;
    for (const file of Array.from(list)) {
      if (files.length >= MAX_FILES) {
        setError("첨부 이미지는 최대 3장까지 올릴 수 있어요.");
        break;
      }
      try {
        const info = await inquiryApi.upload(file);
        const preview = URL.createObjectURL(file);
        previews.current.push(preview);
        setFiles((prev) => [...prev, { ...info, preview }]);
        setError("");
      } catch (e) {
        setError(failureText("이미지를 올리지", toApiError(e)));
      }
    }
    if (input.current) input.current.value = "";
  };

  const submit = async () => {
    setError("");
    if (!title.trim() || !body.trim())
      return setError("제목과 내용을 입력해 주세요.");
    setBusy(true);
    const payload: InquiryInput = {
      kind,
      title: title.trim(),
      body: body.trim(),
      attachmentIds: files.map((f) => Number(f.id)),
    };
    try {
      const saved = initial
        ? await inquiryApi.update(initial.id, payload)
        : await inquiryApi.create(payload);
      onSaved(saved);
    } catch (e) {
      setError(failureText("문의를 접수하지", toApiError(e)));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form
      className="flex flex-col gap-5"
      onSubmit={(e) => {
        e.preventDefault();
        void submit();
      }}
    >
      <label className={fieldClass}>
        <span className={labelClass}>유형</span>
        <select
          className={selectClass}
          value={kind}
          disabled={initial?.appeal}
          onChange={(e) => setKind(e.target.value as InquiryKind)}
        >
          {KINDS.map((k) => (
            <option key={k} value={k}>
              {INQUIRY_KIND_LABEL[k]}
            </option>
          ))}
        </select>
      </label>
      <label className={fieldClass}>
        <span className={labelClass}>
          제목
          <span className={counterClass}>{title.length}/60</span>
        </span>
        <input
          className={inputClass}
          value={title}
          maxLength={60}
          onChange={(e) => setTitle(e.target.value)}
        />
      </label>
      <label className={fieldClass}>
        <span className={labelClass}>
          내용
          <span className={counterClass}>{body.length}/2000</span>
        </span>
        <textarea
          className={`${textareaClass} min-h-[160px]`}
          value={body}
          maxLength={2000}
          onChange={(e) => setBody(e.target.value)}
        />
      </label>
      <div className={fieldClass}>
        <span className={labelClass}>첨부 이미지 (최대 3장)</span>
        <div className="flex flex-wrap gap-3">
          {files.map((f, i) => (
            <div
              key={f.id}
              className="relative grid size-[88px] place-items-center overflow-hidden rounded-md border border-border bg-light text-12 text-muted"
            >
              {f.preview ? (
                // eslint-disable-next-line @next/next/no-img-element
                <img
                  src={f.preview}
                  alt={`첨부 ${i + 1}`}
                  className="size-full object-cover"
                />
              ) : (
                <Icon name="image" size={20} />
              )}
              <button
                type="button"
                aria-label={`첨부 ${i + 1} 삭제`}
                className="absolute top-1 right-1 grid size-6 place-items-center rounded-full bg-ink text-white"
                onClick={() => setFiles(files.filter((x) => x.id !== f.id))}
              >
                <Icon name="close" size={12} />
              </button>
            </div>
          ))}
          {files.length < MAX_FILES && (
            <label className="relative grid size-[88px] cursor-pointer place-items-center rounded-md border border-dashed border-border-strong text-muted hover:border-navy hover:text-navy focus-within:border-navy">
              <input
                ref={input}
                type="file"
                accept="image/jpeg,image/png,image/webp"
                multiple
                className="absolute size-px opacity-0"
                onChange={(e) => void add(e.target.files)}
              />
              <Icon name="plus" size={18} />
            </label>
          )}
        </div>
        <p className={helpClass}>
          첨부는 작성자와 운영진만 볼 수 있어요. 개인정보가 보이지 않게 가려서
          올려 주세요.
        </p>
      </div>
      <FieldMessage state="err">{error}</FieldMessage>
      <div className="flex gap-2">
        <Button type="submit" disabled={busy}>
          {busy ? "보내는 중" : initial ? "수정하기" : "문의하기"}
        </Button>
        {onCancel && (
          <Button type="button" variant="ghost" onClick={onCancel}>
            취소
          </Button>
        )}
      </div>
    </form>
  );
}
