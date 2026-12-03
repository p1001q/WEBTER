import type { MetadataRoute } from "next";
import { SITE_URL } from "@/lib/site";

export default function robots(): MetadataRoute.Robots {
  if (
    process.env.SITE_NOINDEX === "true" ||
    process.env.NEXT_PUBLIC_VERCEL_ENV !== "production"
  )
    return { rules: { userAgent: "*", disallow: "/" } };
  return {
    rules: {
      userAgent: "*",
      allow: "/",
      disallow: [
        "/analytics",
        "/c/",
        "/admin",
        "/mypage",
        "/manage",
        "/notifications",
        "/login",
        "/onboarding",
        "/teams/new",
        "/teams/join",
        "/teams/*/manage",
        "/collections/new",
        "/collections/mine",
        "/collections/*/edit",
        "/services/new",
        "/services/*/edit",
        "/services/*/registered",
        "/support",
        "/sanction",
        "/community/new",
        "/community/*/edit",
      ],
    },
    ...(SITE_URL ? { sitemap: new URL("/sitemap.xml", SITE_URL).href } : {}),
  };
}
