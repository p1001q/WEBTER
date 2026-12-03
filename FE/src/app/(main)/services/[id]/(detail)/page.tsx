import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { mapService } from "@/api/real/serviceApi";
import {
  fetchPublicService,
  serviceImage,
  serviceMetadata,
} from "@/api/real/serviceMeta";
import { JsonLd } from "@/components/seo/JsonLd";
import { CAT } from "@/domain/options";
import { breadcrumbLd, serviceLd } from "@/lib/jsonLd";
import { categoryParam, firstParam, oneOf } from "@/lib/query";
import { noindexMetadata } from "@/lib/seo";
import { ServiceDetailScreen } from "../_components/ServiceDetailScreen";

/** 제목·설명·canonical·OG. 공개 서비스가 아니면(없음·비공개·제재·삭제) 색인하지 않는 기본 값을 쓴다 */
export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return {};
  const { id } = await params;
  const r = await fetchPublicService(id);
  return r.state === "ok" ? serviceMetadata(r.data) : noindexMetadata();
}

export default async function ServiceDetailPage({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<{
    tab?: string | string[];
    rnd?: string | string[];
    mob?: string | string[];
  }>;
}) {
  const { id } = await params;
  // 없음·비공개·제재·삭제는 404, 일시 장애는 오류(5xx)로 응답한다. 운영 중지 공개 서비스는 정상 노출한다
  const found = realAuth ? await fetchPublicService(id) : null;
  if (found?.state === "missing") notFound();
  if (found?.state === "error")
    throw new Error("서비스 정보를 일시적으로 불러오지 못했어요.");
  const initial = found?.state === "ok" ? mapService(found.data) : undefined;
  const sp = await searchParams;
  const tab = oneOf(sp.tab, ["reviews", "comments"] as const);
  // 랜덤 발견으로 들어왔으면 같은 조건(용도·모바일 지원)으로 다음 랜덤을 이어 갈 수 있다
  const rnd = firstParam(sp.rnd);
  const random =
    rnd === undefined
      ? undefined
      : { cat: categoryParam(rnd), mobileOnly: firstParam(sp.mob) === "1" };
  const maker =
    found?.state === "ok"
      ? found.data.team && !found.data.team.moderated
        ? {
            kind: "team" as const,
            name: found.data.team.name,
            path: `/teams/${found.data.team.id}`,
          }
        : found.data.owner
          ? {
              kind: "person" as const,
              name: found.data.owner.nickname,
              path: `/users/${found.data.owner.id}`,
            }
          : null
      : null;
  const category = initial?.cats[0];
  return (
    <>
      {found?.state === "ok" && initial && (
        <JsonLd
          data={[
            serviceLd({
              id,
              name: initial.name,
              tagline: initial.tagline,
              image: serviceImage(found.data),
              categoryLabel: category ? CAT[category].label : null,
              free: initial.price === "free",
              creator: maker,
            }),
            breadcrumbLd([
              { name: "홈", path: "/" },
              ...(category
                ? [
                    {
                      name: CAT[category].label,
                      path: `/latest?cat=${category}`,
                    },
                  ]
                : []),
              { name: initial.name, path: `/services/${id}` },
            ]),
          ]}
        />
      )}
      <ServiceDetailScreen
        key={`${id}|${tab}|${rnd}`}
        id={id}
        tab={tab}
        random={random}
        initialService={initial}
      />
    </>
  );
}
