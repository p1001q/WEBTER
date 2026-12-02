import type { MetadataRoute } from "next";
import { SITE_URL } from "@/lib/site";

/** 첫 연결은 공개 진입 화면만 제공한다. 개별 서비스는 공개 목록의 링크로 발견된다. */
export default function sitemap(): MetadataRoute.Sitemap {
  if (
    !SITE_URL ||
    process.env.SITE_NOINDEX === "true" ||
    process.env.NEXT_PUBLIC_VERCEL_ENV !== "production"
  )
    return [];
  const base = SITE_URL.href;
  return ["/", "/trending", "/popular", "/latest"].map((path) => ({
    url: new URL(path, base).href,
  }));
}
