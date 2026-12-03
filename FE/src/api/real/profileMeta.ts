import type { Metadata } from "next";
import {
  absoluteUrl,
  SITE_DESCRIPTION,
  shareMetadata,
} from "@/lib/shareMetadata";
import { robotsMeta, seoDescription, seoTitle } from "@/lib/seo";
import { fetchPublicJson, type Fetched } from "./publicSeo";

/** 로그인 없이 보이는 프로필 응답(GET /api/users/{id}). 로그인 이메일은 없고 제재된 프로필은 소개·사진이 비어 온다 */
export interface PublicProfile {
  id: string;
  username: string;
  nickname: string;
  avatarUrl?: string | null;
  bio?: string | null;
  links: { kind: string; url: string }[];
  contactEmail?: string | null;
  serviceCount: number;
  receivedLikes: number;
  moderated: boolean;
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** 서버 렌더링에서 프로필 한 건을 로그인 없이 읽는다. 없는 사용자는 `missing`, 일시 장애는 `error` */
export async function fetchPublicProfile(
  id: string,
): Promise<Fetched<PublicProfile>> {
  if (!UUID.test(id)) return { state: "missing" };
  return fetchPublicJson<PublicProfile>(`/api/users/${encodeURIComponent(id)}`);
}

/**
 * 프로필 링크의 제목(닉네임 / @아이디)·설명(한 줄 소개)·이미지(프로필 사진).
 * 제재된(moderated) 프로필은 이름·소개·사진을 쓰지 않고 noindex 의 기본 미리보기로 낸다.
 */
export function profileMetadata(id: string, p: PublicProfile): Metadata {
  if (p.moderated)
    return {
      title: "비공개 프로필",
      description: SITE_DESCRIPTION,
      robots: robotsMeta(false),
      ...shareMetadata({
        title: "비공개 프로필",
        description: SITE_DESCRIPTION,
      }),
    };
  const title = `${p.nickname} / @${p.username}`;
  const description = seoDescription(p.bio, SITE_DESCRIPTION);
  return {
    title: seoTitle(title),
    description,
    robots: robotsMeta(true),
    ...shareMetadata({
      title,
      description,
      path: `/users/${id}`,
      image: absoluteUrl(p.avatarUrl),
    }),
  };
}
