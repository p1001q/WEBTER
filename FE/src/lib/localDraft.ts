/**
 * 브라우저 로컬 임시저장. 서버에는 보내지 않고 이 브라우저에만 남으므로 다른 기기에서는 이어 쓸 수 없다.
 * 저장소를 쓸 수 없는 환경(시크릿 모드·용량 초과)에서는 저장 실패를 돌려줘 화면이 알릴 수 있게 한다.
 */
export interface StoredDraft<T> {
  data: T;
  savedAt: string;
}

export function readDraft<T>(key: string): StoredDraft<T> | null {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as StoredDraft<T>;
    return parsed && typeof parsed.savedAt === "string" && parsed.data
      ? parsed
      : null;
  } catch {
    return null;
  }
}

/** 저장에 성공하면 저장 시각을, 실패하면 null 을 돌려준다 */
export function writeDraft<T>(key: string, data: T): string | null {
  try {
    const savedAt = new Date().toISOString();
    localStorage.setItem(key, JSON.stringify({ data, savedAt }));
    return savedAt;
  } catch {
    return null;
  }
}

export function clearDraft(key: string) {
  try {
    localStorage.removeItem(key);
  } catch {
    /* 저장소를 쓸 수 없으면 지울 것도 없다 */
  }
}

export const draftTimeText = (savedAt: string) =>
  new Date(savedAt).toLocaleString("ko-KR", {
    month: "numeric",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });
