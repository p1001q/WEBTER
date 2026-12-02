import type { AnalyticsChoice } from "./analyticsPolicy";

export const ANALYTICS_CHOICE_EVENT = "webter:analytics-choice";
export const ANALYTICS_SETTINGS_EVENT = "webter:analytics-settings";
export const ANALYTICS_DENIAL_KEY = "webter.analytics-consent.v2";
const LEGACY_KEY = "webter.analytics-consent.v1";

/** Grants belong to this document only. A persistent old grant is never sufficient. */
export class AnalyticsConsent {
  private choice: AnalyticsChoice = null;
  private listeners = new Set<() => void>();
  private broadcast: BroadcastChannel | null = null;
  private failed = false;

  constructor(private win: Window) {
    this.readDenial();
  }

  private readDenial() {
    try {
      if (
        this.win.localStorage.getItem(ANALYTICS_DENIAL_KEY) === "denied" ||
        this.win.localStorage.getItem(LEGACY_KEY) === "denied"
      )
        this.choice = "denied";
    } catch {
      this.failed = true;
    }
  }

  private writable() {
    try {
      const key = `${ANALYTICS_DENIAL_KEY}:probe`;
      this.win.localStorage.setItem(key, "1");
      const ok = this.win.localStorage.getItem(key) === "1";
      this.win.localStorage.removeItem(key);
      return ok;
    } catch {
      return false;
    }
  }

  snapshot = () => this.choice;
  saveFailed = () => this.failed;
  subscribe = (notify: () => void) => {
    this.listeners.add(notify);
    return () => this.listeners.delete(notify);
  };
  private notify() {
    for (const notify of this.listeners) notify();
    this.win.dispatchEvent(new Event(ANALYTICS_CHOICE_EVENT));
  }

  choose(next: Exclude<AnalyticsChoice, null>) {
    if (next === "granted") {
      if (!this.writable()) {
        this.failed = true;
        this.choice = "denied";
        this.notify();
        return false;
      }
      // Remove denial only after a new explicit choice; NEVER persist a grant.
      try {
        this.win.localStorage.removeItem(ANALYTICS_DENIAL_KEY);
        this.win.localStorage.removeItem(LEGACY_KEY);
        if (this.win.localStorage.getItem(ANALYTICS_DENIAL_KEY) !== null)
          throw new Error("denial remains");
      } catch {
        this.failed = true;
        this.choice = "denied";
        this.notify();
        return false;
      }
      this.failed = false;
      this.choice = "granted";
      this.notify();
      return true;
    }
    // Signal the synchronous transport shutdown BEFORE any fallible storage operation.
    this.choice = "denied";
    this.notify();
    try {
      this.win.localStorage.setItem(ANALYTICS_DENIAL_KEY, "denied");
      this.failed =
        this.win.localStorage.getItem(ANALYTICS_DENIAL_KEY) !== "denied";
      this.win.localStorage.removeItem(LEGACY_KEY);
    } catch {
      this.failed = true;
    }
    this.broadcast?.postMessage("denied");
    this.notify();
    return !this.failed;
  }

  canCollect() {
    try {
      return (
        this.choice === "granted" &&
        this.writable() &&
        this.win.localStorage.getItem(ANALYTICS_DENIAL_KEY) !== "denied"
      );
    } catch {
      return false;
    }
  }

  endDocumentGrant = () => {
    if (this.choice === "granted") {
      this.choice = null;
      this.notify();
    }
  };

  connect() {
    const receive = () => {
      this.choice = "denied";
      this.notify();
    };
    const storage = (event: StorageEvent) => {
      if (
        event.key === null ||
        event.key === ANALYTICS_DENIAL_KEY ||
        event.key === LEGACY_KEY
      )
        receive();
    };
    this.win.addEventListener("storage", storage);
    try {
      if ("BroadcastChannel" in this.win) {
        const Channel = (
          this.win as Window & { BroadcastChannel: typeof BroadcastChannel }
        ).BroadcastChannel;
        const channel = new Channel(ANALYTICS_DENIAL_KEY);
        this.broadcast = channel;
        channel.onmessage = (event) => {
          if (event.data === "denied") receive();
        };
      }
    } catch {
      // Storage events still provide the normal cross-tab revocation path.
    }
    const check = () => {
      if (this.choice === "granted" && !this.canCollect()) receive();
    };
    const timer = this.win.setInterval(check, 1000);
    this.win.addEventListener("focus", check);
    return () => {
      this.win.clearInterval(timer);
      this.win.removeEventListener("focus", check);
      this.win.removeEventListener("storage", storage);
      this.broadcast?.close();
      this.broadcast = null;
    };
  }
}

let consent: AnalyticsConsent | null = null;
export const analyticsConsent = () =>
  (consent ??= new AnalyticsConsent(window));
