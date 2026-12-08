/** 점검은 운영자가 명시적으로 켰을 때만 안내한다. API 오류를 점검으로 추정하지 않는다. */
export function shouldShowMaintenance(
  flag: string | undefined,
  pathname: string,
) {
  if (flag !== "true") return false;
  const dependencies = ["/_next/", "/nubi/", "/brand/", "/status/", "/api/"];
  if (dependencies.some((prefix) => pathname.startsWith(prefix))) return false;
  return ![
    "/500.html",
    "/favicon.ico",
    "/icon.png",
    "/apple-icon.png",
    "/robots.txt",
    "/sitemap.xml",
    "/llms.txt",
  ].includes(pathname);
}
