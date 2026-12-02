import type { Metadata } from "next";
import { API_SERVER_BASE } from "../auth/config";
import {
  absoluteUrl,
  SITE_DESCRIPTION,
  shareMetadata,
} from "@/lib/shareMetadata";

interface Envelope<T> {
  success?: boolean;
  data?: T;
}

/** 서버 렌더링에서 비로그인 상태로 공개 API 한 건을 읽는다. 접근 불가·없음·오류는 null */
async function fetchPublic<T>(path: string): Promise<T | null> {
  try {
    const res = await fetch(`${API_SERVER_BASE}${path}`, {
      next: { revalidate: 60 },
      signal: AbortSignal.timeout(5000),
    });
    if (!res.ok) return null;
    const body = (await res.json()) as Envelope<T>;
    return body.success && body.data ? body.data : null;
  } catch {
    return null;
  }
}

const ID = /^[0-9a-zA-Z-]{1,64}$/;

/**
 * 팀 프로필 공유 미리보기. 제재된 팀이거나 접근할 수 없으면 null 이라 기본 미리보기로 나간다.
 * 비로그인으로 읽으므로 제재·비공개 사유나 고유 정보는 담기지 않는다.
 */
export async function teamMetadata(id: string): Promise<Metadata | null> {
  if (!ID.test(id)) return null;
  const t = await fetchPublic<{
    id: string;
    name: string;
    publicId: string | null;
    bio?: string | null;
    avatarUrl?: string | null;
    moderated?: boolean;
  }>(`/api/teams/${encodeURIComponent(id)}`);
  if (!t || t.moderated) return null;
  const title = t.publicId ? `${t.name} / @${t.publicId}` : t.name;
  return {
    title,
    description: t.bio?.trim() || SITE_DESCRIPTION,
    ...shareMetadata({
      title,
      description: t.bio?.trim() || SITE_DESCRIPTION,
      path: `/teams/${encodeURIComponent(t.id)}`,
      image: absoluteUrl(t.avatarUrl),
    }),
  };
}

/** 모음터 공유 미리보기. 공개·정상 상태가 아니면 null */
export async function collectionMetadata(id: string): Promise<Metadata | null> {
  if (!ID.test(id)) return null;
  const c = await fetchPublic<{
    id: string;
    title: string;
    summary?: string | null;
    coverImageUrl?: string | null;
    visibility?: string;
    moderation?: string;
  }>(`/api/collections/${encodeURIComponent(id)}`);
  if (!c || c.visibility !== "PUBLIC" || c.moderation !== "NORMAL") return null;
  return {
    title: c.title,
    description: c.summary?.trim() || SITE_DESCRIPTION,
    ...shareMetadata({
      title: c.title,
      description: c.summary?.trim() || SITE_DESCRIPTION,
      path: `/collections/${encodeURIComponent(c.id)}`,
      image: absoluteUrl(c.coverImageUrl),
    }),
  };
}
