import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import {
  collectionMetadata,
  fetchPublicCollection,
} from "@/api/real/entityMeta";
import type { CollectionNode } from "@/api/collectionTypes";
import { JsonLd } from "@/components/seo/JsonLd";
import { collectionLd } from "@/lib/jsonLd";
import { absoluteUrl, SITE_DESCRIPTION } from "@/lib/shareMetadata";
import { noindexMetadata, seoDescription } from "@/lib/seo";
import { CollectionDetailScreen } from "../_components/CollectionDetailScreen";

/** 모음터 제목·소개·커버(OG)·canonical. 공개·정상이 아니면(없음·비공개·제재·삭제) 색인하지 않는다 */
export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return { title: "모음터" };
  const { id } = await params;
  const r = await fetchPublicCollection(id);
  return r.state === "ok"
    ? collectionMetadata(r.data)
    : noindexMetadata("모음터");
}

/** 화면에 보이는 순서(루트 서비스 → 분류별 서비스)대로 서비스를 모은다 */
function visibleServices(node: CollectionNode): { id: string; name: string }[] {
  return [
    ...node.items.flatMap((i) =>
      i.service ? [{ id: i.service.id, name: i.service.name }] : [],
    ),
    ...node.children.flatMap(visibleServices),
  ];
}

export default async function CollectionPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const found = realAuth ? await fetchPublicCollection(id) : null;
  if (found?.state === "missing") notFound();
  if (found?.state === "error")
    throw new Error("모음터를 일시적으로 불러오지 못했어요.");
  const c = found?.state === "ok" ? found.data : null;
  return (
    <>
      {c && (
        <JsonLd
          data={collectionLd({
            id: c.id,
            name: c.title,
            description: seoDescription(c.summary, SITE_DESCRIPTION),
            image: absoluteUrl(c.coverImageUrl),
            services: visibleServices(c.tree),
          })}
        />
      )}
      <CollectionDetailScreen
        key={id}
        id={id}
        initialCollection={c ?? undefined}
      />
    </>
  );
}
