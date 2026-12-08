import {
  apologize,
  clickAnger,
  createAnger,
  decideJoke,
  isAngry,
  nextAngerCheck,
  tickAnger,
  type AngerState,
  type CalmReason,
} from "./anger";
import { isApology } from "./apology";

/** 한 번에 보낼 수 있는 글자 수와 서버에 함께 보내는 최근 대화 수(구현 중 조정값) */
export const MAX_INPUT = 200;
export const HISTORY_SENT = 6;
/** 탭에 남기는 대화 수 */
export const HISTORY_KEPT = 60;
/** 로고 TER 상태를 유지하는 시간 */
export const LOGO_HOLD_MS = 5000;
const STORAGE_KEY = "webter:nubi:v1";
const JOKE_TEXT = "몰라.";
const JOKE_DELAY_MS = 550;

export interface NubiMessage {
  id: string;
  role: "user" | "nubi";
  text: string;
  error?: boolean;
  /** 다시 보낼 수 있는 오류인지 */
  retryable?: boolean;
}
export interface Rect {
  x: number;
  y: number;
  width: number;
  height: number;
}
export interface NubiPos {
  nx: number;
  ny: number;
}
export type Availability = "unknown" | "on" | "off";

export interface NubiState {
  user: string | null;
  hidden: boolean;
  pos: NubiPos | null;
  /** 로고 W·E·B·마침표가 돌아오는 시각(ms). 페이지 이동·새로고침 중에도 이어진다 */
  restoreAt: number | null;
  messages: NubiMessage[];
  pending: boolean;
  anger: AngerState;
  /** 직전에 화가 풀린 일(몸색 복원·눈 깜빡임용) */
  calm: { reason: CalmReason; at: number } | null;
  /** 로고가 누비를 불렀다는 신호. 호스트가 로고 자리에서 나오는 모션에 쓴다 */
  summon: { id: number; from: Rect } | null;
  availability: Availability;
  remaining: number | null;
}

export interface NubiChatRequest {
  message: string;
  history: { role: "user" | "nubi"; text: string }[];
  angry: boolean;
}
export interface NubiApi {
  status: () => Promise<{ available: boolean; remaining: number | null }>;
  chat: (
    request: NubiChatRequest,
  ) => Promise<{ reply: string; remaining: number | null }>;
}
export interface NubiDeps {
  storage: Pick<Storage, "getItem" | "setItem" | "removeItem"> | null;
  api: NubiApi;
  now: () => number;
  random: () => number;
  setTimer: (fn: () => void, ms: number) => unknown;
  clearTimer: (id: unknown) => void;
  /** 오류에서 사용자에게 보일 메시지와 재시도 여부를 고른다 */
  explain: (error: unknown) => { text: string; retryable: boolean };
}

interface Persisted {
  user: string;
  hidden: boolean;
  pos: NubiPos | null;
  restoreAt: number | null;
  messages: NubiMessage[];
  inflight: boolean;
}

const LOST: NubiMessage = {
  id: "lost",
  role: "nubi",
  text: "답을 받기 전에 화면이 닫혔어요. 다시 물어봐 주세요.",
  error: true,
  retryable: true,
};
const APOLOGY_REPLIES = [
  "흥, 알았어. 이번만 봐줄게.",
  "…사과했으니까 봐줄게.",
  "알았어, 화 풀었어. 이제 물어봐.",
];
const SIGH_TEXT = "하아… 이제 화 풀렸어요. 궁금한 거 물어보세요.";

export function createNubiStore(deps: NubiDeps) {
  const listeners = new Set<() => void>();
  let seq = 0;
  let timer: unknown = null;
  let jokeTimer: unknown = null;
  let state: NubiState = fresh(null);

  function fresh(user: string | null): NubiState {
    return {
      user,
      hidden: false,
      pos: null,
      restoreAt: null,
      messages: [],
      pending: false,
      anger: createAnger(),
      calm: null,
      summon: null,
      availability: "unknown",
      remaining: null,
    };
  }
  const emit = () => listeners.forEach((fn) => fn());
  function save() {
    const s = state;
    if (!s.user || !deps.storage) return;
    const data: Persisted = {
      user: s.user,
      hidden: s.hidden,
      pos: s.pos,
      restoreAt: s.restoreAt,
      messages: s.messages.slice(-HISTORY_KEPT),
      inflight: s.pending,
    };
    try {
      deps.storage.setItem(STORAGE_KEY, JSON.stringify(data));
    } catch {
      /* 저장소를 쓸 수 없으면 이 탭의 메모리에만 둔다 */
    }
  }
  function set(patch: Partial<NubiState>, persist = true) {
    state = { ...state, ...patch };
    if (persist) save();
    emit();
  }
  function read(user: string): Persisted | null {
    try {
      const raw = deps.storage?.getItem(STORAGE_KEY);
      const data = raw ? (JSON.parse(raw) as Persisted) : null;
      return data && data.user === user ? data : null;
    } catch {
      return null;
    }
  }
  const nextId = () => `m${deps.now().toString(36)}${(seq++).toString(36)}`;
  const push = (m: Omit<NubiMessage, "id">, patch: Partial<NubiState> = {}) =>
    set({ messages: [...state.messages, { ...m, id: nextId() }], ...patch });

  function schedule() {
    if (timer !== null) deps.clearTimer(timer);
    timer = null;
    const at = nextAngerCheck(state.anger);
    if (at === null) return;
    timer = deps.setTimer(
      () => {
        timer = null;
        tick();
      },
      Math.max(0, at - deps.now()) + 20,
    );
  }
  function tick() {
    const { state: anger, calmed } = tickAnger(state.anger, deps.now());
    if (anger === state.anger) {
      schedule();
      return;
    }
    set(
      {
        anger,
        ...(calmed ? { calm: { reason: calmed, at: deps.now() } } : {}),
      },
      false,
    );
    if (calmed === "timeout") push({ role: "nubi", text: SIGH_TEXT });
    schedule();
  }

  async function ask(text: string) {
    set({ pending: true });
    const history = state.messages
      .filter((m) => !m.error)
      .slice(-HISTORY_SENT - 1, -1)
      .map((m) => ({ role: m.role, text: m.text }));
    try {
      const res = await deps.api.chat({
        message: text,
        history,
        angry: isAngry(state.anger),
      });
      push(
        { role: "nubi", text: res.reply },
        { pending: false, remaining: res.remaining ?? state.remaining },
      );
    } catch (error) {
      const why = deps.explain(error);
      push(
        { role: "nubi", text: why.text, error: true, retryable: why.retryable },
        { pending: false },
      );
    }
  }

  const api = {
    getState: () => state,
    subscribe(fn: () => void) {
      listeners.add(fn);
      return () => {
        listeners.delete(fn);
      };
    },

    /** 로그인한 회원에 맞춰 이 탭의 상태를 불러온다. 다른 회원이거나 로그아웃이면 비운다. */
    bind(user: string | null) {
      if (state.user === user) return;
      if (timer !== null) deps.clearTimer(timer);
      if (jokeTimer !== null) deps.clearTimer(jokeTimer);
      timer = jokeTimer = null;
      if (!user) {
        try {
          deps.storage?.removeItem(STORAGE_KEY);
        } catch {
          /* 무시 */
        }
        state = fresh(null);
        emit();
        return;
      }
      const saved = read(user);
      state = fresh(user);
      if (saved) {
        state = {
          ...state,
          hidden: saved.hidden,
          pos: saved.pos,
          restoreAt: saved.restoreAt,
          messages: saved.inflight
            ? [...saved.messages, { ...LOST, id: nextId() }]
            : saved.messages,
        };
        if (saved.inflight) save();
      } else {
        save();
      }
      emit();
      void api.loadStatus();
    },
    async loadStatus() {
      try {
        const s = await deps.api.status();
        set(
          { availability: s.available ? "on" : "off", remaining: s.remaining },
          false,
        );
      } catch {
        // 상태를 못 받아도 대화는 시도해 본다. 실패하면 오류 안내와 재시도가 나온다
        set({ availability: "on" }, false);
      }
    },

    setPos: (pos: NubiPos) => set({ pos }),
    /** 누비를 닫는다(화면 밖으로 나간 뒤). 화난 상태와 연타 기록도 비운다 */
    hide() {
      if (timer !== null) deps.clearTimer(timer);
      timer = null;
      set({ hidden: true, anger: createAnger(), calm: null });
    },
    show() {
      set({ hidden: false });
    },

    /** 로고 마침표를 눌러 누비를 부른다. 호출은 로고가 회원·홈·숨김 상태를 확인한 뒤에만 한다. */
    summon(from: Rect, animate = true) {
      set({
        hidden: false,
        restoreAt: deps.now() + LOGO_HOLD_MS,
        // 홈을 벗어난 뒤 끝난 호출은 나오는 모션 없이 상태만 반영한다
        summon: animate ? { id: ++seq, from } : null,
      });
    },
    setRestoreAt: (restoreAt: number | null) => set({ restoreAt }),
    consumeSummon: () => set({ summon: null }, false),

    /** 누비를 클릭했다. 연타를 센다(대화 여부와 무관, 차감 없음). */
    click() {
      const now = deps.now();
      const before = state.anger;
      const anger = clickAnger(before, now);
      set({ anger }, false);
      schedule();
      return {
        angry: isAngry(anger),
        becameAngry: !isAngry(before) && isAngry(anger),
      };
    },

    /** 질문을 보낸다. 응답 대기 중이거나 입력이 올바르지 않으면 보내지 않고 false. */
    send(raw: string): boolean {
      const text = raw.trim();
      if (!state.user || state.pending || state.availability === "off")
        return false;
      if (!text || text.length > MAX_INPUT) return false;
      push({ role: "user", text });
      const angry = isAngry(state.anger);
      const apology = isApology(text);
      if (angry && apology) {
        // 사과는 장난 확률보다 먼저 처리하며 AI 호출도 필요 없다
        if (timer !== null) deps.clearTimer(timer);
        timer = null;
        set(
          {
            anger: apologize(),
            calm: { reason: "apology", at: deps.now() },
          },
          false,
        );
        push({
          role: "nubi",
          text: APOLOGY_REPLIES[
            Math.floor(deps.random() * APOLOGY_REPLIES.length)
          ],
        });
        return true;
      }
      if (decideJoke(angry, apology, deps.random)) {
        set({ pending: true });
        jokeTimer = deps.setTimer(() => {
          jokeTimer = null;
          push({ role: "nubi", text: JOKE_TEXT }, { pending: false });
        }, JOKE_DELAY_MS);
        return true;
      }
      void ask(text);
      return true;
    },

    /** 마지막 오류 답변을 지우고 직전 질문을 다시 보낸다(자동 재요청은 하지 않는다). */
    retry(): boolean {
      if (state.pending || state.availability === "off") return false;
      const last = state.messages[state.messages.length - 1];
      if (!last?.error || !last.retryable) return false;
      const rest = state.messages.slice(0, -1);
      const question = [...rest].reverse().find((m) => m.role === "user");
      if (!question) return false;
      set({ messages: rest });
      void ask(question.text);
      return true;
    },
  };
  return api;
}
export type NubiStore = ReturnType<typeof createNubiStore>;
