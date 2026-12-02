export function analyticsBrowser({
  path = "/",
  values = new Map(),
  permitted = true,
} = {}) {
  const frames = [],
    messages = [],
    cookies = new Map();
  const faults = { read: false, write: false, remove: false };
  const location = new URL(`https://app.webter.store${path}`);
  const window = Object.assign(new EventTarget(), {
    location,
    innerHeight: 800,
    scrollY: 1200,
    setInterval: () => 1,
    clearInterval: () => {},
    localStorage: {
      getItem(k) {
        if (faults.read) throw Error("read blocked");
        return values.get(k) ?? null;
      },
      setItem(k, v) {
        if (faults.write) throw Error("write blocked");
        values.set(k, v);
      },
      removeItem(k) {
        if (faults.remove) throw Error("remove blocked");
        values.delete(k);
      },
    },
  });
  const child = {
    dataLayer: [],
    gtag() {},
    postMessage(data) {
      messages.push(data);
    },
    document: {
      createElement: () => ({}),
      head: {
        appendChild(node) {
          child.policy = node.content;
        },
      },
    },
  };
  const document = {
    title: "SYNTHETIC_PRIVATE_TITLE",
    referrer: "https://app.webter.store/users/synthetic-private-id?q=synthetic",
    documentElement: { scrollHeight: 2000 },
    get cookie() {
      return [...cookies].map(([k, v]) => `${k}=${v}`).join("; ");
    },
    set cookie(value) {
      const [k, v] = value.split(";")[0].split("=");
      if (value.includes("Max-Age=0")) cookies.delete(k);
      else cookies.set(k, v);
    },
    createElement: () => ({
      contentWindow: child,
      setAttribute(k, v) {
        this[k] = v;
      },
      remove() {
        this.removed = true;
      },
    }),
    body: {
      appendChild(node) {
        frames.push(node);
      },
    },
  };
  return {
    window,
    document,
    frames,
    messages,
    child,
    faults,
    values,
    cookies,
    permitted,
  };
}
