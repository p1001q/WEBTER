import type { Metadata } from "next";
import { realAuth } from "@/api/auth/config";
import { fetchServiceMeta, serviceMetadata } from "@/api/real/serviceMeta";
import { categoryParam, firstParam, oneOf } from "@/lib/query";
import { ServiceDetailScreen } from "./_components/ServiceDetailScreen";

/** 링크를 공유했을 때 보이는 이름·소개·썸네일(OG). 목업이거나 공개 서비스가 아니면 기본 값을 쓴다 */
export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return {};
  const { id } = await params;
  const meta = await fetchServiceMeta(id);
  return meta ? serviceMetadata(id, meta) : {};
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
  const sp = await searchParams;
  const tab = oneOf(sp.tab, ["reviews", "comments"] as const);
  // 랜덤 발견으로 들어왔으면 같은 조건(용도·모바일 지원)으로 다음 랜덤을 이어 갈 수 있다
  const rnd = firstParam(sp.rnd);
  const random =
    rnd === undefined
      ? undefined
      : { cat: categoryParam(rnd), mobileOnly: firstParam(sp.mob) === "1" };
  return (
    <ServiceDetailScreen
      key={`${id}|${tab}|${rnd}`}
      id={id}
      tab={tab}
      random={random}
    />
  );
}
