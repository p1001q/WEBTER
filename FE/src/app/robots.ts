import type { MetadataRoute } from "next";
import { BLOCKED_PATHS, SEARCH_BOTS, TRAINING_BOTS } from "@/lib/robotsPolicy";
import { indexingAllowed } from "@/lib/seo";
import { siteHref } from "@/lib/site";

// 환경 변수(SITE_NOINDEX)를 요청 때 반영한다
export const dynamic = "force-dynamic";

export default function robots(): MetadataRoute.Robots {
  // 운영 origin 이 아니면(Preview·개발·QA·환경 미확인) 모든 크롤러를 막는다
  if (!indexingAllowed()) return { rules: { userAgent: "*", disallow: "/" } };
  const sitemap = siteHref("/sitemap.xml");
  return {
    rules: [
      ...[...SEARCH_BOTS, "*"].map((userAgent) => ({
        userAgent,
        allow: "/",
        disallow: BLOCKED_PATHS,
      })),
      ...TRAINING_BOTS.map((userAgent) => ({ userAgent, disallow: "/" })),
    ],
    ...(sitemap ? { sitemap } : {}),
  };
}
