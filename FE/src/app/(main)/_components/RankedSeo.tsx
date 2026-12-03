import type { Metadata } from "next";
import { JsonLd } from "@/components/seo/JsonLd";
import type { CategoryId } from "@/api/types";
import { CAT } from "@/domain/options";
import { POLICY } from "@/domain/policy";
import { breadcrumbLd, listPageLd } from "@/lib/jsonLd";
import { categoryParam, type Raw } from "@/lib/query";
import { robotsMeta, seoTitle } from "@/lib/seo";
import { shareMetadata } from "@/lib/shareMetadata";

export type RankedKind = "trending" | "popular" | "latest";

const KIND: Record<RankedKind, { label: string; desc: string }> = {
  trending: {
    label: "트렌딩",
    desc: `최근 ${POLICY.trendingDays}일 동안 이용하기·추천·저장 반응이 많이 늘어난 웹 서비스`,
  },
  popular: {
    label: "인기",
    desc: "이용하기·추천·저장 반응을 많이 받은 웹 서비스",
  },
  latest: { label: "최신", desc: "최근에 등록된 웹 서비스" },
};

/** 대표 탐색 주소: 종류 + (유효한 카테고리). 그 밖의 쿼리(공유·캠페인 파라미터 등)는 canonical 에서 제외한다 */
export const rankedPath = (kind: RankedKind, cat?: CategoryId) =>
  `/${kind}${cat ? `?cat=${cat}` : ""}`;

function copy(kind: RankedKind, cat?: CategoryId) {
  const k = KIND[kind];
  const title = cat
    ? `${CAT[cat].label} 웹 서비스 ${k.label}`
    : `웹 서비스 ${k.label}`;
  const description = `${cat ? `${CAT[cat].label} 용도의 ` : ""}${k.desc}를 WEBTER에서 확인해 보세요.`;
  return { title, description };
}

/**
 * 트렌딩·인기·최신 대표 페이지(카테고리 포함)의 메타. 카테고리 쿼리 때문에 noindex 하지 않고
 * canonical 을 대표 주소로 정규화한다.
 */
export function rankedMetadata(kind: RankedKind, rawCat: Raw): Metadata {
  const cat = categoryParam(rawCat);
  const { title, description } = copy(kind, cat);
  return {
    title: seoTitle(title),
    description,
    robots: robotsMeta(true),
    ...shareMetadata({ title, description, path: rankedPath(kind, cat) }),
  };
}

export function RankedJsonLd({
  kind,
  cat,
}: {
  kind: RankedKind;
  cat?: CategoryId;
}) {
  const { title, description } = copy(kind, cat);
  return (
    <JsonLd
      data={[
        listPageLd({ name: title, description, path: rankedPath(kind, cat) }),
        breadcrumbLd([
          { name: "홈", path: "/" },
          { name: title, path: rankedPath(kind, cat) },
        ]),
      ]}
    />
  );
}
