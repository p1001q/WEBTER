import { llmsTxt } from "@/lib/llmsTxt";
import { indexingAllowed } from "@/lib/seo";

// 환경 변수로 주소를 만들므로 요청 때 만든다
export const dynamic = "force-dynamic";

/** 운영 origin 에서만 제공한다(Preview·개발·QA 는 404) */
export function GET() {
  const body = indexingAllowed() ? llmsTxt() : null;
  if (!body) return new Response("Not Found", { status: 404 });
  return new Response(body, {
    headers: {
      "Content-Type": "text/plain; charset=utf-8",
      "Cache-Control": "public, max-age=0, s-maxage=3600",
    },
  });
}
