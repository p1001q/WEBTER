"use client";

import { useRef } from "react";
import { Icon } from "@/components/ui/Icon";
import { SafeImg } from "@/components/ui/SafeImg";
import { IMAGE_MAX } from "@/domain/community";

const removeImageClass =
  "absolute top-1.5 right-1.5 grid size-7 place-items-center rounded-full border-0 bg-ink text-white";
const MAX_BYTES = 5 * 1024 * 1024;
const TYPES = ["image/jpeg", "image/png", "image/webp"];

const read = (file: File) =>
  new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(new Error("read"));
    reader.readAsDataURL(file);
  });

/**
 * 게시글 이미지 선택(최대 5장). 고른 이미지는 data 주소로 들고 있다가 글을 올릴 때 저장소에 올린다.
 * 이미 서버에 있는 이미지(수정 화면)는 주소 그대로 보여 준다.
 */
export function ImagePicker({
  value,
  onChange,
  onError,
  disabled,
}: {
  value: string[];
  onChange: (next: string[]) => void;
  onError: (message: string) => void;
  disabled?: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  const pick = async (files: FileList | null) => {
    if (!files) return;
    const next = [...value];
    for (const file of Array.from(files)) {
      if (next.length >= IMAGE_MAX) {
        onError(`이미지는 최대 ${IMAGE_MAX}장까지 올릴 수 있어요.`);
        break;
      }
      if (!TYPES.includes(file.type)) {
        onError("JPG, PNG, WebP 이미지만 올릴 수 있어요.");
        continue;
      }
      if (file.size > MAX_BYTES) {
        onError("이미지는 장당 5MB 이하만 올릴 수 있어요.");
        continue;
      }
      try {
        next.push(await read(file));
      } catch {
        onError("이미지를 읽지 못했어요.");
      }
    }
    onChange(next);
    if (input.current) input.current.value = "";
  };
  return (
    <div className="flex flex-wrap gap-3">
      {value.map((src, i) => (
        <div
          key={src.slice(-40) + i}
          className="relative size-[104px] overflow-hidden rounded-md border border-border bg-light"
        >
          <SafeImg
            src={src}
            className="size-full object-cover"
            fallback={<Icon name="image" size={22} />}
          />
          {!disabled && (
            <button
              type="button"
              className={removeImageClass}
              aria-label={`이미지 ${i + 1} 삭제`}
              onClick={() => onChange(value.filter((_, j) => j !== i))}
            >
              <Icon name="close" size={14} />
            </button>
          )}
        </div>
      ))}
      {!disabled && value.length < IMAGE_MAX && (
        <label className="relative grid size-[104px] cursor-pointer place-items-center rounded-md border border-dashed border-border-strong bg-card text-center text-12 text-muted hover:border-navy hover:text-navy focus-within:border-navy">
          <input
            ref={input}
            type="file"
            accept={TYPES.join(",")}
            multiple
            className="absolute size-px opacity-0"
            onChange={(e) => void pick(e.target.files)}
          />
          <span className="flex flex-col items-center gap-1">
            <Icon name="plus" size={18} />
            {value.length}/{IMAGE_MAX}
          </span>
        </label>
      )}
    </div>
  );
}
