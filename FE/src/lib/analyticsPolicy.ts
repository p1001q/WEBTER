/** Only these existing public surfaces are eligible. Profiles/collections need Claude's gate. */
export function analyticsPage(pathname: string): string | null {
  if (
    ["/", "/trending", "/popular", "/latest", "/search", "/random"].includes(
      pathname,
    )
  )
    return pathname;
  // Public state MUST additionally be confirmed by the provider. No asset ID goes outside.
  if (/^\/services\/\d{1,18}$/.test(pathname)) return "/services/detail";
  return null;
}

/** Coarse approved categories only; never export arbitrary domains or referrer paths. */
export function analyticsEntryChannel(referrer: string): string {
  if (!referrer) return "direct_or_unknown";
  try {
    const ref = new URL(referrer);
    if (ref.origin === ANALYTICS_ORIGIN) return "internal";
    if (
      [
        "www.google.com",
        "www.google.co.kr",
        "google.com",
        "google.co.kr",
      ].includes(ref.hostname)
    )
      return "google_search";
    if (["search.naver.com", "m.search.naver.com"].includes(ref.hostname))
      return "naver_search";
    if (
      [
        "instagram.com",
        "www.instagram.com",
        "l.instagram.com",
        "www.youtube.com",
        "youtube.com",
        "x.com",
        "t.co",
      ].includes(ref.hostname)
    )
      return "social";
    return "other";
  } catch {
    return "direct_or_unknown";
  }
}

/** Body recording stays blocked until vendor/privacy verification is complete. */
export function clarityPage(_url: URL): boolean {
  void _url;
  return false;
}

/** Unapproved UTM/campaign values are not exported. P1 campaign design is separate. */
export function analyticsCampaign(_url: URL): Record<string, string> {
  void _url;
  return {};
}

export type AnalyticsSettings = {
  enabled: boolean;
  gaId: string;
  clarityId: string;
};
export const ANALYTICS_ORIGIN = "https://app.webter.store";

export function analyticsSettings(env: {
  enabled?: string;
  gaId?: string;
  clarityId?: string;
  production: boolean;
  vercelEnv?: string;
  siteUrl?: string;
  noindex?: string;
}): AnalyticsSettings {
  return {
    enabled:
      env.enabled === "true" &&
      env.production &&
      env.vercelEnv === "production" &&
      env.siteUrl?.replace(/\/$/, "") === ANALYTICS_ORIGIN &&
      env.noindex !== "true",
    gaId: /^G-[A-Z0-9]+$/.test(env.gaId ?? "") ? env.gaId! : "",
    clarityId: /^[a-z0-9]{5,30}$/.test(env.clarityId ?? "")
      ? env.clarityId!
      : "",
  };
}

// Kept for migration/read compatibility. v1 grants are deliberately never restored.
export const ANALYTICS_CONSENT_KEY = "webter.analytics-consent.v1";
export type AnalyticsChoice = "granted" | "denied" | null;
export function readAnalyticsChoice(
  storage: Pick<Storage, "getItem">,
): AnalyticsChoice {
  try {
    return storage.getItem(ANALYTICS_CONSENT_KEY) === "denied"
      ? "denied"
      : null;
  } catch {
    return null;
  }
}
