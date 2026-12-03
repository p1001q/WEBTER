import { headers } from "next/headers";
import type { JsonLd as JsonLdData } from "@/lib/jsonLd";
import { serializeJsonLd } from "@/lib/seo";

/**
 * 구조화 데이터 `<script type="application/ld+json">`. 서버에서만 그린다.
 * 사용자 입력이 섞여도 스크립트가 끝나지 않도록 serializeJsonLd 가 `<`·`>`·`&` 를 이스케이프하고,
 * 요청별 CSP nonce 를 붙여 기존 보안 헤더 정책과 맞춘다.
 */
export async function JsonLd({
  data,
}: {
  data: (JsonLdData | null | undefined) | (JsonLdData | null | undefined)[];
}) {
  const items = (Array.isArray(data) ? data : [data]).filter(
    (d): d is JsonLdData => !!d,
  );
  if (items.length === 0) return null;
  const nonce = (await headers()).get("x-nonce") ?? undefined;
  return (
    <>
      {items.map((d, i) => (
        <script
          key={i}
          type="application/ld+json"
          nonce={nonce}
          dangerouslySetInnerHTML={{ __html: serializeJsonLd(d) }}
        />
      ))}
    </>
  );
}
