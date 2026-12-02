import { ANALYTICS_SETTINGS } from "@/lib/analyticsConfig";
import { ANALYTICS_ORIGIN } from "@/lib/analyticsPolicy";
import { analyticsFrameScript } from "@/lib/analyticsFrame";

export const dynamic = "force-dynamic";

export function GET(request: Request) {
  const host = request.headers.get("host");
  if (
    !ANALYTICS_SETTINGS.enabled ||
    !ANALYTICS_SETTINGS.gaId ||
    host !== new URL(ANALYTICS_ORIGIN).host ||
    new URL(request.url).search
  )
    return new Response(null, {
      status: 404,
      headers: { "Cache-Control": "no-store" },
    });
  const nonce = crypto.randomUUID().replace(/-/g, "");
  return new Response(
    `<!doctype html><html lang="ko"><head><meta charset="utf-8"><title>WEBTER</title></head><body><script nonce="${nonce}">${analyticsFrameScript(ANALYTICS_SETTINGS.gaId)}</script></body></html>`,
    {
      headers: {
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "no-store",
        "Referrer-Policy": "no-referrer",
        "X-Content-Type-Options": "nosniff",
        "X-Robots-Tag": "noindex, nofollow, noarchive",
        "Content-Security-Policy": [
          "default-src 'none'",
          `script-src 'nonce-${nonce}' 'strict-dynamic'`,
          "connect-src https://www.googletagmanager.com https://*.google-analytics.com",
          "img-src https://*.google-analytics.com",
          "frame-src 'none'",
          "frame-ancestors 'self'",
          "base-uri 'none'",
          "form-action 'none'",
        ].join("; "),
      },
    },
  );
}
