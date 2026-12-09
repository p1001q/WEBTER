import type { AutofillResult } from "@/api/real/aiApi";
import { ID_BY_CODE } from "@/api/real/codes";
import type { CategoryId } from "@/api/types";
import { POLICY } from "@/domain/policy";
import type { FormState } from "./serviceFormState";

export const DESC_INPUT_MAX = 3000;
export const MD_FILE_MAX_CHARS = 30000;
export const MD_FILE_MAX_BYTES = 200 * 1024;

/** AI 가 제안한 값 하나가 양식에 어떻게 반영되는지 */
export type ApplyStatus = "apply" | "kept" | "blank";

export interface ApplyPlan {
  /** 양식에 합칠 값(빈 항목만) */
  patch: Partial<FormState>;
  status: Record<"name" | "tagline" | "desc" | "cats" | "tags", ApplyStatus>;
}

export const hasValue = (v: string | readonly unknown[]) =>
  typeof v === "string" ? v.trim().length > 0 : v.length > 0;

/** 백엔드 카테고리 코드를 화면 id 로 바꾸고 모르는 코드·중복은 버린다(최대 개수 안에서) */
export function categoryIds(codes: string[]): CategoryId[] {
  const ids: CategoryId[] = [];
  for (const code of codes) {
    const id = ID_BY_CODE[code];
    if (id && !ids.includes(id) && ids.length < POLICY.maxCategories)
      ids.push(id);
  }
  return ids;
}

/**
 * 제안 값을 양식에 반영하는 계획. 사용자가 이미 쓴 항목은 그대로 두고(kept), 비어 있는 항목만 채운다(apply).
 * AI 가 확인하지 못해 비워 둔 항목은 blank 이며 아무것도 바꾸지 않는다.
 */
/**
 * 줄바꿈 없이 한 줄로 온 Markdown(제목·목록이 이어 붙은 경우)의 제목·목록 앞에 줄바꿈을 넣어 구조를 살린다.
 * 이미 줄바꿈이 있는 글은 그대로 둔다.
 */
export function withMarkdownBreaks(text: string): string {
  if (text.includes("\n")) return text;
  return text
    .replace(/\s+(#{2,3}\s)/g, "\n\n$1")
    .replace(/(#{2,3}\s[^-\n]*?)\s+-\s/g, "$1\n- ")
    .replace(/\s+-\s(?=\S)/g, "\n- ");
}

export function planApply(
  form: FormState,
  r: AutofillResult,
  /** true 이면 이미 입력한 값도 AI 제안으로 바꾼다(항목별로 사용자가 반영 여부를 고른다) */
  overwrite = false,
): ApplyPlan {
  const patch: Partial<FormState> = {};
  const status = {} as ApplyPlan["status"];
  const text = (
    key: "name" | "tagline" | "desc",
    suggested: string,
    max?: number,
  ) => {
    const value = suggested.trim();
    if (!value || (max && value.length > max)) status[key] = "blank";
    else if (!overwrite && hasValue(form[key])) status[key] = "kept";
    else {
      status[key] = "apply";
      patch[key] = value;
    }
  };
  text("name", r.name);
  text("tagline", r.tagline);
  text("desc", withMarkdownBreaks(r.description));
  const cats = categoryIds(r.categories);
  if (!cats.length) status.cats = "blank";
  else if (!overwrite && hasValue(form.cats)) status.cats = "kept";
  else {
    status.cats = "apply";
    patch.cats = cats;
  }
  const tags = r.tags.slice(0, POLICY.maxTags);
  if (!tags.length) status.tags = "blank";
  else if (!overwrite && hasValue(form.tags)) status.tags = "kept";
  else {
    status.tags = "apply";
    patch.tags = tags;
  }
  return { patch, status };
}

/** 반영될 항목이 하나라도 있는지(이미지 후보 선택은 따로 센다) */
export const hasAnythingToApply = (plan: ApplyPlan) =>
  Object.values(plan.status).some((s) => s === "apply");

/** MD 파일 검사. 문제가 있으면 안내 문구, 없으면 null */
export function checkMarkdownFile(file: {
  name: string;
  size: number;
}): string | null {
  if (!/\.(md|markdown|txt)$/i.test(file.name))
    return "MD(.md) 또는 텍스트(.txt) 파일만 올릴 수 있어요.";
  if (file.size > MD_FILE_MAX_BYTES)
    return `파일이 너무 커요. ${MD_FILE_MAX_BYTES / 1024}KB 이하만 올릴 수 있어요.`;
  return null;
}

/** 분석에 쓸 자료를 한 줄로 정리한다: `서비스 주소 · 설명 · MD 파일 · GitHub` */
export function materialLine(input: {
  description: string;
  markdown: string;
  github: string;
}): string {
  return [
    "서비스 주소",
    input.description.trim() && "설명 텍스트",
    input.markdown.trim() && "MD 파일",
    input.github.trim() && "공개 GitHub",
  ]
    .filter(Boolean)
    .join(" · ");
}

/** 현재 양식에서 비어 있는 항목에만 값을 합친다(모달이 열려 있는 사이 값이 바뀌었어도 쓴 값은 지키지 않고 덮지 않는다) */
export function mergeIntoEmpty(
  form: FormState,
  patch: Partial<FormState>,
): FormState {
  const next = { ...form };
  for (const key of Object.keys(patch) as (keyof FormState)[]) {
    const current = form[key];
    const empty =
      current == null ||
      (typeof current === "string" && !current.trim()) ||
      (Array.isArray(current) && current.length === 0);
    if (empty) (next as Record<string, unknown>)[key] = patch[key];
  }
  return next;
}
