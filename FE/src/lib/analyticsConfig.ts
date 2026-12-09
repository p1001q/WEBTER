import { analyticsSettings } from "./analyticsPolicy";

/** Vercel Preview와 개발 환경은 운영 ID를 설정해도 수집하지 않는다. */
export const ANALYTICS_SETTINGS = analyticsSettings({
  enabled: process.env.NEXT_PUBLIC_ANALYTICS_ENABLED,
  gaId: process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID,
  clarityId: process.env.NEXT_PUBLIC_CLARITY_PROJECT_ID,
  clarityEnabled: process.env.NEXT_PUBLIC_CLARITY_ENABLED,
  production: process.env.NODE_ENV === "production",
  vercelEnv: process.env.NEXT_PUBLIC_VERCEL_ENV,
  siteUrl: process.env.NEXT_PUBLIC_SITE_URL,
  noindex: process.env.SITE_NOINDEX,
});
