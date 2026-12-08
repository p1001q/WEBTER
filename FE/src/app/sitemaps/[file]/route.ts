import { indexingAllowed } from "@/lib/seo";
import { SITE_URL } from "@/lib/site";
import { parseSitemapId, sitemapEntries, sitemapXml } from "@/lib/sitemap";

// 요청마다 공개 대상을 조회한다. 삭제·비공개 전환이 공유 캐시에 남지 않게 한다
export const dynamic = "force-dynamic";

/** `/sitemaps/<id>.xml`. 운영 origin 이 아니거나 알 수 없는 id 는 404, 백엔드 일시 장애는 503(빈 파일을 내지 않는다) */
export async function GET(
  _request: Request,
  { params }: { params: Promise<{ file: string }> },
) {
  const { file } = await params;
  const id = file.endsWith(".xml") ? file.slice(0, -4) : "";
  if (
    !SITE_URL ||
    !indexingAllowed() ||
    (id !== "pages" && !parseSitemapId(id))
  )
    return new Response("Not Found", { status: 404 });
  try {
    return new Response(sitemapXml(await sitemapEntries(id)), {
      headers: {
        "Content-Type": "application/xml; charset=utf-8",
        "Cache-Control": "no-store",
      },
    });
  } catch {
    return new Response("Service Unavailable", {
      status: 503,
      headers: { "Retry-After": "300", "Cache-Control": "no-store" },
    });
  }
}
