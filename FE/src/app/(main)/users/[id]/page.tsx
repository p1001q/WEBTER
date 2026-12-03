import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { fetchPublicProfile, profileMetadata } from "@/api/real/profileMeta";
import { profileToUser } from "@/api/real/profileApi";
import { fetchPublicJson } from "@/api/real/publicSeo";
import { mapService, type BackendService } from "@/api/real/serviceApi";
import type { Page } from "@/api/teamTypes";
import { JsonLd } from "@/components/seo/JsonLd";
import { personProfileLd } from "@/lib/jsonLd";
import { absoluteUrl } from "@/lib/shareMetadata";
import { noindexMetadata } from "@/lib/seo";
import { ProfileScreen } from "./_components/ProfileScreen";

/** 닉네임·소개·프로필 사진(OG)·canonical. 없는 사용자는 색인하지 않고, 제재된 프로필은 이름·소개를 쓰지 않는다 */
export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return {};
  const { id } = await params;
  const r = await fetchPublicProfile(id);
  return r.state === "ok" ? profileMetadata(id, r.data) : noindexMetadata();
}

export default async function ProfilePage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const found = realAuth ? await fetchPublicProfile(id) : null;
  if (found?.state === "missing") notFound();
  if (found?.state === "error")
    throw new Error("프로필을 일시적으로 불러오지 못했어요.");
  const profile = found?.state === "ok" ? found.data : null;
  // 서비스 탭 첫 페이지(전체)를 서버에서 함께 받아 서버 HTML 에 담는다. 실패하면 브라우저가 받는다
  const services =
    profile && !profile.moderated
      ? await fetchPublicJson<Page<BackendService>>(
          `/api/users/${encodeURIComponent(id)}/services?scope=all&page=0&size=20`,
        )
      : null;
  return (
    <>
      {profile && !profile.moderated && (
        <JsonLd
          data={personProfileLd({
            id,
            nickname: profile.nickname,
            username: profile.username,
            bio: profile.bio?.trim() ?? "",
            image: absoluteUrl(profile.avatarUrl),
          })}
        />
      )}
      <ProfileScreen
        key={id}
        id={id}
        initialUser={
          profile
            ? profileToUser({ ...profile, bio: profile.bio ?? "" })
            : undefined
        }
        initialServices={
          services?.state === "ok"
            ? { ...services.data, items: services.data.items.map(mapService) }
            : undefined
        }
      />
    </>
  );
}
