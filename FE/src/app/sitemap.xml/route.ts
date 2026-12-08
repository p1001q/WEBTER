import { indexingAllowed } from "@/lib/seo";
import { SITE_URL } from "@/lib/site";
import { fetchSitemapCounts, sitemapIds, sitemapIndexXml } from "@/lib/sitemap";

// 사이트맵 파일 목록(인덱스). 검색엔진에는 이 주소 하나만 제출하면 된다
export const dynamic = "force-dynamic";

export async function GET() {
  if (!SITE_URL || !indexingAllowed())
    return new Response("Not Found", { status: 404 });
  try {
    return new Response(
      sitemapIndexXml(sitemapIds(await fetchSitemapCounts())),
      {
        headers: {
          "Content-Type": "application/xml; charset=utf-8",
          "Cache-Control": "no-store",
        },
      },
    );
  } catch {
    // 일시 장애. 빈 인덱스를 내보내지 않고 재시도하게 한다
    return new Response("Service Unavailable", {
      status: 503,
      headers: { "Retry-After": "300", "Cache-Control": "no-store" },
    });
  }
}
