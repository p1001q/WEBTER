import { NextRequest, NextResponse } from "next/server";
import { securityHeaders } from "./lib/securityHeaders";
import { ANALYTICS_SETTINGS } from "./lib/analyticsConfig";
import { shouldShowMaintenance } from "./lib/maintenance";
import { MAINTENANCE_HTML } from "./lib/maintenanceDocument";

/** 페이지 응답의 CSP는 여기서만 관리한다. 외부에서 받은 nonce·CSP는 덮어쓴다. */
export function proxy(request: NextRequest) {
  const nonce = Buffer.from(
    crypto.getRandomValues(new Uint8Array(16)),
  ).toString("base64");
  const policy = securityHeaders({
    nonce,
    development: process.env.NODE_ENV === "development",
    apiBase: process.env.NEXT_PUBLIC_API_BASE_URL,
    uploadOrigins: process.env.CSP_UPLOAD_ORIGINS,
    analytics: ANALYTICS_SETTINGS,
    tossWidget: (process.env.NEXT_PUBLIC_TOSS_CLIENT_KEY ?? "").startsWith(
      "test_",
    ),
  });
  const headers = new Headers(request.headers);
  headers.set("x-nonce", nonce);
  headers.set("Content-Security-Policy", policy["Content-Security-Policy"]);
  const maintenance = shouldShowMaintenance(
    process.env.WEBTER_MAINTENANCE_MODE,
    request.nextUrl.pathname,
  );
  const response = maintenance
    ? new NextResponse(MAINTENANCE_HTML, {
        status: 503,
        headers: { "Content-Type": "text/html; charset=utf-8" },
      })
    : NextResponse.next({ request: { headers } });
  if (maintenance) {
    response.headers.set("Cache-Control", "no-store");
    response.headers.set("X-Robots-Tag", "noindex, nofollow");
    response.headers.set("Retry-After", "300");
  }
  for (const [key, value] of Object.entries(policy))
    response.headers.set(key, value);
  return response;
}

export const config = {
  matcher: [
    "/((?!_next/static|_next/image|favicon.ico|robots.txt|sitemap.xml|sitemaps/|llms.txt|analytics/ga-frame$).*)",
  ],
};
