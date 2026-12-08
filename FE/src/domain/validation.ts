import { compressImage } from "@/lib/imageCompress";
import type { UsernameChange } from "@/api/types";
import { POLICY } from "./policy";

export type FieldState = "idle" | "format" | "ok" | "taken";
/** 입력 검증 상태 → 메시지 색상 */
export const msgState = (s: FieldState): "ok" | "idle" | "err" =>
  s === "ok" ? "ok" : s === "idle" ? "idle" : "err";
export interface FieldCheck {
  state: FieldState;
  msg?: string;
}

/** 닉네임 길이 안내 — 입력칸 도움말과 길이 오류 메시지가 함께 쓴다 */
export const NICK_RULE_HINT = `공백 포함 ${POLICY.nickMax}글자까지 입력할 수 있어요. 한글·영문·숫자·공백을 각각 1글자로 세어요.`;

/* 서비스 주소 — R-URL. 형식 검사는 클라이언트, 접속·중복 검사는 서버(api.checkServiceUrl) */
const SOURCE_HOSTS = ["github.com", "gitlab.com", "bitbucket.org"];
export interface UrlFormatCheck {
  state: "idle" | "format" | "pass";
  msg?: string;
  source?: boolean;
  host?: string;
}
export function urlFormat(v: string): UrlFormatCheck {
  const t = v.trim();
  if (!t) return { state: "idle" };
  let u: URL;
  try {
    u = new URL(t);
  } catch {
    return {
      state: "format",
      msg: "올바른 주소 형식이 아니에요. https:// 로 시작하는 전체 주소를 입력하세요.",
    };
  }
  if (u.protocol !== "https:")
    return { state: "format", msg: "https 주소만 등록할 수 있어요." };
  const h = u.hostname.replace(/^www\./, "");
  if (SOURCE_HOSTS.includes(h))
    return {
      state: "format",
      msg: "배포된 주소를 입력하세요. GitHub 저장소 주소는 아래 GitHub 링크 칸에 입력할 수 있어요.",
      source: true,
    };
  return { state: "pass", host: h };
}
export const normUrl = (v: string) =>
  v.trim().replace(/\/+$/, "").toLowerCase();

export function githubCheck(v: string): string | null {
  const t = v.trim();
  if (!t) return null;
  return /^https:\/\/github\.com\/[\w.-]+\/[\w.-]+\/?$/.test(t)
    ? null
    : "GitHub 저장소 주소만 입력할 수 있어요. 예: https://github.com/아이디/저장소";
}

/* 아이디·닉네임 — R-ACCOUNT. takenHandles 는 서버 중복 확인을 대신하는 목록이다 */
export function handleCheck(
  v: string,
  takenHandles: string[],
  selfHandle?: string,
  opts: { required?: boolean } = {},
): FieldCheck {
  if (!v) {
    return opts.required
      ? { state: "format", msg: "아이디를 입력해 주세요." }
      : { state: "idle" };
  }
  const key = v.toLowerCase();
  if (!key.trim())
    return { state: "format", msg: "공백만으로는 만들 수 없어요." };
  if (/\s/.test(key))
    return { state: "format", msg: "아이디에는 공백을 쓸 수 없어요." };
  if (key.length < POLICY.idMin || key.length > POLICY.idMax)
    return {
      state: "format",
      msg: `${POLICY.idMin}~${POLICY.idMax}자로 입력하세요.`,
    };
  if (!/^[a-z0-9._]+$/.test(key))
    return {
      state: "format",
      msg: "영문·숫자·마침표(.)·밑줄(_)만 쓸 수 있어요.",
    };
  if (!/[a-z0-9]/.test(key))
    return {
      state: "format",
      msg: "기호만으로는 만들 수 없어요. 영문이나 숫자를 한 글자 이상 넣어 주세요.",
    };
  if (key.startsWith(".") || key.endsWith("."))
    return { state: "format", msg: "마침표(.)로 시작하거나 끝낼 수 없어요." };
  if (key.includes(".."))
    return { state: "format", msg: "마침표(.)를 연달아 쓸 수 없어요." };
  if (key !== selfHandle?.toLowerCase() && takenHandles.includes(key))
    return { state: "taken", msg: "이미 사용 중인 아이디예요." };
  return { state: "ok", msg: "사용할 수 있는 아이디예요." };
}
export function nickCheck(
  v: string,
  opts: { required?: boolean } = {},
): FieldCheck {
  if (!v) {
    return opts.required
      ? { state: "format", msg: "닉네임을 입력해 주세요." }
      : { state: "idle" };
  }
  if (!v.trim())
    return { state: "format", msg: "공백만으로는 만들 수 없어요." };
  if (v !== v.trim())
    return { state: "format", msg: "앞뒤 공백은 쓸 수 없어요." };
  if (/\s{2,}/.test(v))
    return { state: "format", msg: "공백은 한 칸씩만 쓸 수 있어요." };
  if (!/^[가-힣A-Za-z0-9 ]+$/.test(v))
    return {
      state: "format",
      msg: "한글·영문·숫자와 중간 공백만 쓸 수 있어요. 자음·모음만 쓴 글자, 기호, 이모지는 쓸 수 없어요.",
    };
  if (v.length < POLICY.nickMin || v.length > POLICY.nickMax)
    return {
      state: "format",
      msg: `너무 길어요(${v.length}글자). ${NICK_RULE_HINT}`,
    };
  return {
    state: "ok",
    msg: "좋은 닉네임이에요. 닉네임은 다른 사람과 같아도 돼요.",
  };
}

/** 아이디 변경 제한(인스타그램 방식 제안): 최근 N일 안에 M번까지 바꿀 수 있다 */
export function handleChangeStatus(
  changes: string[] | undefined,
  today: string,
) {
  const day = 24 * 60 * 60 * 1000;
  const t = new Date(today).getTime();
  const recent = (changes ?? [])
    .map((d) => new Date(d).getTime())
    .filter((c) => t - c < POLICY.handleChangeDays * day)
    .sort((x, y) => x - y);
  const left = Math.max(0, POLICY.handleChangeMax - recent.length);
  // 가장 오래된 변경이 기간을 벗어나면 다시 바꿀 수 있다
  const waitDays =
    left > 0 || !recent.length
      ? 0
      : Math.ceil((recent[0] + POLICY.handleChangeDays * day - t) / day);
  return { left, waitDays };
}

/** 아이디 변경 한도를 서버 응답(`usernameChange`)과 같은 모양으로 계산한다(목업용) */
export function handleChangeInfo(
  changes: string[] | undefined,
  today: string,
): UsernameChange {
  const { left, waitDays } = handleChangeStatus(changes, today);
  const next = new Date(new Date(today).getTime() + waitDays * 86_400_000);
  return {
    remaining: left,
    nextChangeAt: left > 0 ? null : next.toISOString(),
  };
}

/**
 * 한도를 모두 썼어도 다음 변경 가능 시각이 지났다면 다시 바꿀 수 있는 상태로 본다(서버 응답은 시각이 지나도 저절로 갱신되지 않는다).
 * 실제 횟수는 서버가 저장할 때 다시 검사하므로, 지금은 최소 1번 바꿀 수 있다고만 안내한다.
 */
export function reopenedChange(
  info: UsernameChange,
  nowMs: number,
): UsernameChange {
  if (info.remaining > 0 || !info.nextChangeAt) return info;
  return Date.parse(info.nextChangeAt) <= nowMs
    ? { remaining: 1, nextChangeAt: null }
    : info;
}

/** 다음 변경 가능 시각을 한국 시간으로 보여 준다. 예: 2026년 12월 3일 오후 2:30 */
export function fmtChangeAt(iso: string): string {
  return new Date(iso).toLocaleString("ko-KR", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "long",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });
}

/* 이미지 파일 */
export const IMAGE_UNREADABLE =
  "이미지를 읽을 수 없어요. 다른 파일을 골라 주세요.";

export function imageError(f: File): string | null {
  if (!(POLICY.imageTypes as readonly string[]).includes(f.type))
    return "JPG, PNG, WebP 파일만 올릴 수 있어요.";
  if (f.size > POLICY.imageSelectMaxMB * 1024 * 1024)
    return `${POLICY.imageSelectMaxMB}MB 이하의 이미지만 올릴 수 있어요. (선택한 파일 ${(f.size / 1048576).toFixed(1)}MB)`;
  return null;
}
const dataUrlOf = (b: Blob) =>
  new Promise<string>((res) => {
    const r = new FileReader();
    r.onloadend = () => res(typeof r.result === "string" ? r.result : "");
    r.readAsDataURL(b);
  });
/**
 * 고른 이미지를 올릴 수 있는 data 주소로 읽는다. 긴 변을 줄이고 WebP 로 바꿔 용량을 줄인 뒤 읽으며,
 * 줄이지 못했는데 서버 한도(imageMaxMB)를 넘으면 읽지 못한 것으로 보고 빈 문자열을 돌려준다.
 * square 이면 가운데를 1:1로 잘라 프로필·팀 이미지처럼 정사각형으로 쓰게 한다.
 */
export const readAsURL = async (
  f: File,
  options: { square?: boolean } = {},
) => {
  const blob = await compressImage(f, options);
  if (blob.size > POLICY.imageMaxMB * 1024 * 1024) return "";
  return dataUrlOf(blob);
};
export const imgSize = (src: string) =>
  new Promise<[number, number]>((res) => {
    const i = new Image();
    i.onload = () => res([i.naturalWidth, i.naturalHeight]);
    i.onerror = () => res([0, 0]);
    i.src = src;
  });
