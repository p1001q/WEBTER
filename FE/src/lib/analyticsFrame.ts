import { EXTERNAL_EVENTS } from "./analyticsEvents";

/** Runs only in the disposable same-origin frame, never in the application's DOM. */
export function analyticsFrameScript(gaId: string): string {
  return `"use strict";
(() => {
  const gaId = ${JSON.stringify(gaId)};
  const rules = ${JSON.stringify(EXTERNAL_EVENTS)};
  let initialized = false;
  let active = true;
  let tagReady = false;
  const allowedPage = value => typeof value === "string" &&
    /^https:\\/\\/app\\.webter\\.store\\/(?:trending|popular|latest|search|random|services\\/detail)?$/.test(value);
  const validEvent = data => {
    if (!Object.hasOwn(rules, data.name) || !data.params || typeof data.params !== "object") return false;
    const schema = rules[data.name], entries = Object.entries(data.params);
    return entries.length === Object.keys(schema).length && entries.every(([k,v]) =>
      Object.hasOwn(schema,k) && (k === "image_position"
        ? Number.isInteger(v) && v >= 1 && v <= 20
        : typeof v === "string" && schema[k].includes(v)));
  };
  window.dataLayer = [];
  window.gtag = function() { if (active && (tagReady || window.dataLayer.length < 100)) window.dataLayer.push(arguments); };
  window.addEventListener("message", event => {
    if (event.source !== parent || event.origin !== location.origin || !active) return;
    const data = event.data;
    if (!data || !allowedPage(data.page)) return;
    if (data.kind === "init" && !initialized) {
      if (!["direct_or_unknown", "internal", "google_search", "naver_search", "social", "other"].includes(data.entry_channel)) return;
      initialized = true;
      // 실제 GA4는 config에 send_page_view:false를 줘도 태그가 불러와질 때 자동 page_view를 하나 보낸다(2026-12-03 실측).
      // 그 자동 page_view가 프레임 주소(/analytics/ga-frame)로 기록되고 우리가 보내던 page_view와 겹쳐 두 번 집계됐다.
      // 프레임 주소를 부모의 허용된 정적 경로로 맞춰 자동 page_view 하나만 그 경로로 나가게 하고 직접 보내던 것은 없앤다.
      history.replaceState(null, "", new URL(data.page).pathname);
      window.gtag("consent", "default", {
        analytics_storage: "granted", ad_storage: "denied",
        ad_user_data: "denied", ad_personalization: "denied"
      });
      window.gtag("js", new Date());
      window.gtag("config", gaId, {
        send_page_view: false, allow_google_signals: false,
        allow_ad_personalization_signals: false,
        page_location: data.page, page_referrer: "", page_title: "WEBTER",
        campaign_source: "", campaign_medium: "", campaign_name: "",
        campaign_id: "", campaign_term: "", campaign_content: "",
        entry_channel: data.entry_channel
      });
      const script = document.createElement("script");
      script.src = "https://www.googletagmanager.com/gtag/js?id=" + gaId;
      script.async = true;
      script.onload = () => { tagReady = true; };
      script.onerror = () => {
        active = false;
        window["ga-disable-" + gaId] = true;
        window.dataLayer.length = 0;
        window.gtag = () => {};
      };
      script.nonce = document.currentScript?.nonce || document.querySelector("script[nonce]")?.nonce || "";
      document.head.appendChild(script);
    } else if (initialized && data.kind === "event" && validEvent(data)) {
      window.gtag("event", data.name, {
        ...data.params, send_to: gaId,
        page_location: data.page, page_referrer: "", page_title: "WEBTER"
      });
    } else if (initialized && data.kind === "scroll") {
      window.gtag("event", "scroll", {
        send_to: gaId, percent_scrolled: 90,
        page_location: data.page, page_referrer: "", page_title: "WEBTER"
      });
    }
  });
})();`;
}
