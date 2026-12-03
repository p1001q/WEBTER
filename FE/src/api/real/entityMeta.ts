import type { Metadata } from "next";
import type { CollectionDetail } from "../collectionTypes";
import type { TeamDetail } from "../teamTypes";
import {
  absoluteUrl,
  SITE_DESCRIPTION,
  shareMetadata,
} from "@/lib/shareMetadata";
import { robotsMeta, seoDescription, seoTitle } from "@/lib/seo";
import { fetchPublicJson, type Fetched } from "./publicSeo";

const ID = /^[0-9a-zA-Z-]{1,64}$/;

/**
 * 팀 프로필을 로그인 없이 읽는다. 서버가 비로그인에게는 role·manage 를 비워 주지만,
 * 서버 렌더링 결과가 조회자별 정보를 담지 않도록 여기서도 한 번 더 비운다.
 */
export async function fetchPublicTeam(
  id: string,
): Promise<Fetched<TeamDetail>> {
  if (!ID.test(id)) return { state: "missing" };
  const r = await fetchPublicJson<TeamDetail>(
    `/api/teams/${encodeURIComponent(id)}`,
  );
  return r.state === "ok"
    ? { state: "ok", data: { ...r.data, role: null, manage: null } }
    : r;
}

/**
 * 모음터를 로그인 없이 읽는다. 공개이고 정상(제재 아님)이 아니면 `missing` 이다.
 * 조회자별 항목(좋아요·저장·관리 권한)은 비워 둔다.
 */
export async function fetchPublicCollection(
  id: string,
): Promise<Fetched<CollectionDetail>> {
  if (!ID.test(id)) return { state: "missing" };
  const r = await fetchPublicJson<
    CollectionDetail & { visibility?: string; moderation?: string }
  >(`/api/collections/${encodeURIComponent(id)}`);
  if (r.state !== "ok") return r;
  if (r.data.visibility !== "PUBLIC" || r.data.moderation !== "NORMAL")
    return { state: "missing" };
  return {
    state: "ok",
    data: {
      ...r.data,
      liked: false,
      saved: false,
      canLike: false,
      canSave: false,
      manage: null,
    },
  };
}

/**
 * 팀 프로필 메타. 제재된 팀은 서버가 이름·아이디·소개·이미지를 가려 주므로(moderated),
 * 그 값을 쓰지 않고 noindex 의 기본 미리보기로 낸다.
 */
export function teamMetadata(t: TeamDetail): Metadata {
  if (t.moderated)
    return {
      title: "비공개된 팀",
      description: SITE_DESCRIPTION,
      robots: robotsMeta(false),
      ...shareMetadata({ title: "비공개된 팀", description: SITE_DESCRIPTION }),
    };
  const title = t.publicId ? `${t.name} / @${t.publicId}` : t.name;
  const description = seoDescription(t.bio, SITE_DESCRIPTION);
  return {
    title: seoTitle(title),
    description,
    robots: robotsMeta(true),
    ...shareMetadata({
      title,
      description,
      path: `/teams/${encodeURIComponent(t.id)}`,
      image: absoluteUrl(t.avatarUrl),
    }),
  };
}

/** 모음터 메타 */
export function collectionMetadata(c: CollectionDetail): Metadata {
  const description = seoDescription(c.summary, SITE_DESCRIPTION);
  return {
    title: seoTitle(c.title),
    description,
    robots: robotsMeta(true),
    ...shareMetadata({
      title: c.title,
      description,
      path: `/collections/${encodeURIComponent(c.id)}`,
      image: absoluteUrl(c.coverImageUrl),
    }),
  };
}
