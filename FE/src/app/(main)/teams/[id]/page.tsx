import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { fetchPublicTeam, teamMetadata } from "@/api/real/entityMeta";
import { fetchPublicJson } from "@/api/real/publicSeo";
import { mapService, type BackendService } from "@/api/real/serviceApi";
import type { Page } from "@/api/teamTypes";
import { JsonLd } from "@/components/seo/JsonLd";
import { teamProfileLd } from "@/lib/jsonLd";
import { absoluteUrl } from "@/lib/shareMetadata";
import { noindexMetadata } from "@/lib/seo";
import { TeamProfileScreen } from "../_components/TeamProfileScreen";

/** 팀 이름·소개·이미지(OG)·canonical. 없거나 접근할 수 없으면 색인하지 않고, 제재된 팀은 이름·소개를 쓰지 않는다 */
export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return { title: "팀" };
  const { id } = await params;
  const r = await fetchPublicTeam(id);
  return r.state === "ok" ? teamMetadata(r.data) : noindexMetadata("팀");
}

export default async function TeamPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const found = realAuth ? await fetchPublicTeam(id) : null;
  if (found?.state === "missing") notFound();
  if (found?.state === "error")
    throw new Error("팀 정보를 일시적으로 불러오지 못했어요.");
  const team = found?.state === "ok" ? found.data : null;
  const services =
    team && !team.moderated
      ? await fetchPublicJson<Page<BackendService>>(
          `/api/teams/${encodeURIComponent(id)}/services?page=0&size=20`,
        )
      : null;
  return (
    <>
      {team && !team.moderated && (
        <JsonLd
          data={teamProfileLd({
            id: team.id,
            name: team.name,
            publicId: team.publicId,
            bio: team.bio?.trim() ?? "",
            image: absoluteUrl(team.avatarUrl),
          })}
        />
      )}
      <TeamProfileScreen
        key={id}
        id={id}
        initialTeam={team ?? undefined}
        initialServices={
          services?.state === "ok"
            ? { ...services.data, items: services.data.items.map(mapService) }
            : undefined
        }
      />
    </>
  );
}
