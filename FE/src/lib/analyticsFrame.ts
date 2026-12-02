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
    /^https:\\/\\/app\\.webter\\.store\\/(?:trending|popular|latest|search|services\\/detail)?$/.test(value);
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
      window.gtag("event", "page_view", {
        send_to: gaId, page_location: data.page, page_referrer: "", page_title: "WEBTER"
      });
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
