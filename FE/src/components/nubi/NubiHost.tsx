"use client";

import { createPortal } from "react-dom";
import {
  useCallback,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
  type KeyboardEvent as ReactKeyboardEvent,
} from "react";
import { heatOf, isAngry } from "@/lib/nubi/anger";
import {
  FREE,
  SETTLE,
  bounds,
  clampTo,
  createJelly,
  jellyScale,
  placePanel,
  releaseVelocity,
  stepInertia,
  stepJelly,
  type Jelly,
  type Sample,
  type Vec,
} from "@/lib/nubi/physics";
import { emergenceFrame, type SourceRect } from "@/lib/nubi/emergence";
import { nubiStore } from "@/lib/nubi/singleton";
import { NubiChatPanel } from "./NubiChatPanel";
import { NUBI_WELCOME_EVENT, NubiWelcome } from "./NubiWelcome";
import { NubiFigure } from "./NubiFigure";
import { createRig, type Face } from "./nubiRig";

const FAREWELL =
  "필요하면 위쪽 로고의 마침표를 눌러 다시 불러 주세요. 그럼 안녕!";
const FAREWELL_MS = 2300;
const SWIM_MS = 1100;
const MARGIN = 16;
const DRAG_START = 6;

const store = nubiStore;
const useNubi = () =>
  useSyncExternalStore(store.subscribe, store.getState, store.getState);
const mediaQuery = (q: string) =>
  typeof window !== "undefined" && window.matchMedia(q).matches;

interface View {
  w: number;
  h: number;
  top: number;
  left: number;
}
function viewport(): View {
  const v = window.visualViewport;
  return v
    ? { w: v.width, h: v.height, top: v.offsetTop, left: v.offsetLeft }
    : { w: window.innerWidth, h: window.innerHeight, top: 0, left: 0 };
}

type Mode = "idle" | "drag" | "fling" | "settle" | "emerge" | "exit";

/**
 * 홈에서 로그인한 회원에게 보이는 누비. 표시 여부·위치·대화는 탭(sessionStorage)에 남긴다.
 * 홈 화면이 마운트하며, 로고(헤더)가 부르면 로고 자리에서 나온다.
 */
export function NubiHost() {
  const s = useNubi();
  const [leaving, setLeaving] = useState(false);
  if (!s.user || (s.hidden && !leaving)) return null;
  return <NubiStage setLeaving={setLeaving} />;
}

function NubiStage({ setLeaving }: { setLeaving: (v: boolean) => void }) {
  const s = useNubi();
  const [chatOpen, setChatOpen] = useState(false);
  const [phase, setPhase] = useState<"live" | "farewell" | "swim">("live");
  const wrap = useRef<HTMLDivElement>(null);
  // 환영 인사가 떠 있는 동안에는 평소 누비를 가려 화면에 누비가 둘이 되지 않게 한다
  useEffect(() => {
    const onWelcome = (e: Event) => {
      const el = wrap.current;
      if (el)
        el.style.visibility = (e as CustomEvent<boolean>).detail
          ? "hidden"
          : "visible";
    };
    window.addEventListener(NUBI_WELCOME_EVENT, onWelcome);
    return () => window.removeEventListener(NUBI_WELCOME_EVENT, onWelcome);
  }, []);
  const panel = useRef<HTMLDivElement>(null);
  const chatRef = useRef(false);
  const phaseRef = useRef(phase);
  const api = useRef<{
    open: () => void;
    kick: (x: number, y: number) => void;
  } | null>(null);

  useEffect(() => {
    chatRef.current = chatOpen;
  }, [chatOpen]);
  useEffect(() => {
    phaseRef.current = phase;
  }, [phase]);

  const openChat = useCallback(() => {
    setChatOpen(true);
    api.current?.open();
  }, []);
  const collapse = useCallback(() => {
    setChatOpen(false);
    wrap.current?.focus();
  }, []);
  const hide = useCallback(() => {
    setChatOpen(false);
    setLeaving(true);
    setPhase("farewell");
    store.hide();
  }, [setLeaving]);

  // 종료: 안내 말풍선을 잠깐 보인 뒤 화면 밖으로 헤엄쳐 나간다
  useEffect(() => {
    if (phase !== "farewell") return;
    const t = setTimeout(() => setPhase("swim"), FAREWELL_MS);
    return () => clearTimeout(t);
  }, [phase]);

  // 모션 엔진: 위치·관성·말랑한 몸·시선·깜빡임. 렌더 없이 속성만 바꾼다
  useEffect(() => {
    const box = wrap.current;
    const svg = box?.querySelector<SVGSVGElement>("svg");
    if (!box || !svg) return;
    const apply = createRig(svg);
    let compact = mediaQuery("(max-width: 640px), (pointer: coarse)");
    let reduced = mediaQuery("(prefers-reduced-motion: reduce)");
    const sizeOf = () => (compact ? 64 : 104);
    let size = sizeOf();
    let view = viewport();
    let pos: Vec = { x: 0, y: 0 };
    let vel: Vec = { x: 0, y: 0 };
    let prevVel: Vec = { x: 0, y: 0 };
    let jelly: Jelly = createJelly();
    let mode: Mode = "idle";
    let modeAt = 0;
    let emerge: SourceRect | null = null;
    let emergeScale = 1;
    let exit: { from: Vec; dir: 1 | -1 } | null = null;
    let pointer: Vec | null = null;
    let gaze: Vec = { x: 0, y: 0 };
    let heat = heatOf(store.getState().anger);
    let blink = 0;
    let blinkAt = performance.now() + 2500;
    let blinkQueue = 0;
    let blinkStart = 0;
    let lastCalm = store.getState().calm?.at ?? 0;
    let frame = 0;
    let last = performance.now();
    const t0 = last;

    const area = () => bounds({ width: view.w, height: view.h }, size, MARGIN);
    const home = (): Vec => {
      const b = area();
      const p = store.getState().pos;
      if (compact || !p) return { x: b.maxX, y: b.maxY };
      return {
        x: b.minX + p.nx * (b.maxX - b.minX),
        y: b.minY + p.ny * (b.maxY - b.minY),
      };
    };
    const persist = () => {
      if (compact) return;
      const b = area();
      const nx = b.maxX > b.minX ? (pos.x - b.minX) / (b.maxX - b.minX) : 1;
      const ny = b.maxY > b.minY ? (pos.y - b.minY) / (b.maxY - b.minY) : 1;
      store.setPos({
        nx: Math.min(1, Math.max(0, nx)),
        ny: Math.min(1, Math.max(0, ny)),
      });
    };
    const setMode = (m: Mode, now: number) => {
      mode = m;
      modeAt = now;
    };
    pos = home();

    function startEmerge(
      from: { x: number; y: number; width: number; height: number },
      now: number,
    ) {
      emerge = { ...from, x: from.x - view.left, y: from.y - view.top };
      const initial = emergenceFrame(emerge, home(), size, 0);
      pos = initial.pos;
      emergeScale = initial.scale;
      vel = { x: 0, y: 0 };
      prevVel = vel;
      jelly = createJelly();
      setMode("emerge", now);
    }
    // 호출 신호는 나오는 모션이 끝난 뒤에 지운다. 효과가 개발 모드에서 두 번 실행돼도(StrictMode) 모션이 사라지지 않고,
    // 같은 호출로 모션을 다시 시작하지도 않는다(호출 번호로 구분).
    let handledSummon = 0;
    const takeSummon = (now: number) => {
      const sm = store.getState().summon;
      if (!sm || sm.id === handledSummon) return;
      handledSummon = sm.id;
      startEmerge(sm.from, now);
    };
    takeSummon(last);
    const unsub = store.subscribe(() => takeSummon(performance.now()));

    api.current = {
      open() {
        // 대화를 시작하면 급정지하지 않고 감속하며 자리를 잡는다
        if (mode === "fling" || mode === "idle")
          setMode("settle", performance.now());
        jelly = { ...jelly, vy: jelly.vy - 2.2 };
      },
      kick(x, y) {
        jelly = { ...jelly, vx: jelly.vx + x, vy: jelly.vy + y };
      },
    };

    function layoutPanel() {
      const el = panel.current;
      if (!el) return;
      const p = placePanel(pos, size, { width: view.w, height: view.h });
      el.style.left = `${view.left + p.left}px`;
      el.style.bottom = `${window.innerHeight - (view.top + view.h) + p.bottom}px`;
      el.style.width = `${p.width}px`;
      el.style.setProperty("--nubi-bubble-max", `${p.bubbleMax}px`);
    }

    function tick(now: number) {
      frame = requestAnimationFrame(tick);
      const dt = Math.max(0.001, Math.min(0.05, (now - last) / 1000));
      last = now;
      const st = store.getState();
      const t = (now - t0) / 1000;

      if (phaseRef.current === "swim" && mode !== "exit") {
        exit = {
          from: { ...pos },
          dir: pos.x + size / 2 < view.w / 2 ? -1 : 1,
        };
        setMode("exit", now);
        setChatOpenSafe(false);
      }

      if (mode === "fling" || mode === "settle") {
        const r = stepInertia(
          { pos, vel },
          dt,
          area(),
          mode === "settle" ? SETTLE : FREE,
        );
        pos = r.body.pos;
        vel = r.body.vel;
        if (reduced) {
          pos = clampTo(pos, area());
          vel = { x: 0, y: 0 };
        }
        if (r.rest || reduced) {
          setMode("idle", now);
          persist();
        }
      } else if (mode === "emerge" && emerge) {
        const previous = pos;
        const pose = emergenceFrame(
          emerge,
          home(),
          size,
          reduced ? Infinity : now - modeAt,
        );
        pos = pose.pos;
        emergeScale = pose.scale;
        vel = { x: (pos.x - previous.x) / dt, y: (pos.y - previous.y) / dt };
        if (pose.done) {
          emerge = null;
          emergeScale = 1;
          store.consumeSummon();
          setMode("idle", now);
          vel = { x: 0, y: 0 };
          jelly = { ...jelly, vy: jelly.vy + (reduced ? 0 : 1.2) };
        }
      } else if (mode === "exit" && exit) {
        const k = Math.min(1, (now - modeAt) / (reduced ? 1 : SWIM_MS));
        const e = k * k;
        const targetX = exit.dir < 0 ? -size * 1.6 : view.w + size * 0.6;
        const nx = exit.from.x + (targetX - exit.from.x) * e;
        const ny = exit.from.y + Math.sin(k * 14) * 14 * (reduced ? 0 : 1);
        vel = { x: (nx - pos.x) / dt, y: (ny - pos.y) / dt };
        pos = { x: nx, y: ny };
        if (k >= 1) {
          cancelAnimationFrame(frame);
          exit = null;
          setLeaving(false);
          return;
        }
      } else if (compact && mode === "idle") {
        pos = home();
      } else if (mode === "idle" && view.w !== 0) {
        // 화면이 바뀌어 밖으로 밀려났다면 안으로 되돌린다
        const inside = clampTo(pos, area());
        if (inside.x !== pos.x || inside.y !== pos.y) setMode("fling", now);
      }

      const accel: Vec = {
        x: Math.max(-14000, Math.min(14000, (vel.x - prevVel.x) / dt)),
        y: Math.max(-14000, Math.min(14000, (vel.y - prevVel.y) / dt)),
      };
      prevVel = vel;
      jelly = reduced ? createJelly() : stepJelly(jelly, accel, dt);
      const sc = jellyScale(jelly);

      // 시선: 마우스 포인터를 따라간다(몸은 따라가지 않는다)
      let target: Vec = { x: 0, y: 0 };
      if (pointer && !reduced && !compact) {
        const cx = pos.x + size / 2;
        const cy = pos.y + size / 2;
        const dx = pointer.x - cx;
        const dy = pointer.y - cy;
        const d = Math.hypot(dx, dy) || 1;
        const reach = Math.min(1, d / 120);
        target = { x: (dx / d) * reach, y: (dy / d) * reach };
      }
      const g = 1 - Math.exp(-dt * 14);
      gaze = {
        x: gaze.x + (target.x - gaze.x) * g,
        y: gaze.y + (target.y - gaze.y) * g,
      };

      // 깜빡임
      if (st.calm && st.calm.at !== lastCalm) {
        lastCalm = st.calm.at;
        blinkQueue = 2;
        blinkAt = now + 350;
      }
      if (!blinkStart && now >= blinkAt) {
        blinkStart = now;
      }
      if (blinkStart) {
        const k = (now - blinkStart) / 170;
        blink = k >= 1 ? 0 : Math.sin(Math.PI * k);
        if (k >= 1) {
          blinkStart = 0;
          if (blinkQueue > 0) blinkQueue -= 1;
          blinkAt =
            blinkQueue > 0 ? now + 140 : now + 2500 + Math.random() * 3500;
        }
      }

      // 붉어짐은 천천히 오르고 천천히 가라앉는다
      const heatTarget = heatOf(st.anger);
      const rate = heatTarget > heat ? 0.9 : 0.4;
      heat +=
        Math.sign(heatTarget - heat) *
        Math.min(Math.abs(heatTarget - heat), rate * dt);

      const face: Face =
        mode === "drag" ? "grabbed" : isAngry(st.anger) ? "angry" : "normal";
      const idleMove = !reduced && mode !== "exit" && mode !== "emerge";
      const breath = idleMove ? Math.sin(t * 3.6) * 0.025 : 0;
      const swim = mode === "exit" && !reduced;
      apply({
        squash: {
          sx: sc.sx * (1 + breath),
          sy: sc.sy / (1 + breath),
          angle: sc.angle,
        },
        lift: idleMove ? Math.sin(t * 1.8) * 26 : 0,
        hair: {
          x: -jelly.jx * 70 + (idleMove ? Math.sin(t * 2.3) * 7 : 0),
          y: -jelly.jy * 70 + (idleMove ? Math.cos(t * 2.9) * 5 : 0),
        },
        tail: swim
          ? Math.sin(t * 16) * 20
          : idleMove
            ? Math.sin(t * 3.1) * 6 - jelly.jx * 55
            : 0,
        mouth: st.pending && !reduced ? 1 + Math.sin(t * 9) * 0.13 : 1,
        gaze,
        face,
        blink,
        heat,
      });

      // 둥둥: 놓인 자리 주변의 작은 흔들림(저장 위치에는 반영하지 않는다)
      const driftX = idleMove && mode === "idle" ? Math.sin(t * 0.9) * 3.5 : 0;
      const driftY = idleMove && mode === "idle" ? Math.cos(t * 1.3) * 3 : 0;
      const scale = mode === "emerge" ? emergeScale : 1;
      box!.style.transform = `translate3d(${view.left + pos.x + driftX}px, ${view.top + pos.y + driftY}px, 0) scale(${scale})`;
      box!.style.opacity = mode === "exit" && reduced ? "0" : "1";
      layoutPanel();
    }
    function setChatOpenSafe(v: boolean) {
      setChatOpen(v);
    }

    // ---- 입력 ----
    let down: {
      id: number;
      start: Vec;
      offset: Vec;
      samples: Sample[];
      moved: boolean;
    } | null = null;
    const onPointerMove = (e: PointerEvent) => {
      if (e.pointerType !== "touch") pointer = { x: e.clientX, y: e.clientY };
      if (!down || e.pointerId !== down.id || compact) return;
      const now = performance.now();
      const dist = Math.hypot(
        e.clientX - down.start.x,
        e.clientY - down.start.y,
      );
      if (!down.moved && dist > DRAG_START) {
        down.moved = true;
        setMode("drag", now);
        setChatOpenSafe(false);
      }
      if (!down.moved) return;
      // 브라우저가 묶어 전달한 움직임도 원래 입력 간격으로 기록한다.
      const batch = e.getCoalescedEvents?.() ?? [];
      for (const sample of batch.length ? batch : [e]) {
        const t = now - Math.max(0, e.timeStamp - sample.timeStamp);
        down.samples.push({ x: sample.clientX, y: sample.clientY, t });
      }
      // 표본 개수가 아니라 시간을 기준으로 보관해 고주사율 마우스의 속도도 놓치지 않는다.
      while (down.samples.length > 2 && now - down.samples[1].t > 120)
        down.samples.shift();
      pos = clampTo(
        { x: e.clientX - down.offset.x, y: e.clientY - down.offset.y },
        {
          minX: -size * 0.4,
          minY: -size * 0.4,
          maxX: view.w - size * 0.6,
          maxY: view.h - size * 0.6,
        },
      );
    };
    const onPointerUp = (e: PointerEvent) => {
      if (!down || e.pointerId !== down.id) return;
      const d = down;
      down = null;
      const now = performance.now();
      if (d.moved) {
        const lastSample = d.samples[d.samples.length - 1];
        if (
          e.type === "pointerup" &&
          (lastSample.x !== e.clientX || lastSample.y !== e.clientY)
        )
          d.samples.push({ x: e.clientX, y: e.clientY, t: now });
        const v =
          reduced || e.type === "pointercancel"
            ? { x: 0, y: 0 }
            : releaseVelocity(d.samples, now);
        vel = v;
        prevVel = v;
        setMode("fling", now);
        return;
      }
      if (e.type === "pointerup") handleClick();
    };
    const handleClick = () => {
      const r = store.click();
      jelly = { ...jelly, vy: jelly.vy + 1.6 };
      if (r.becameAngry) jelly = { ...jelly, vx: jelly.vx + 3 };
      setChatOpenSafe(true);
      api.current?.open();
    };
    const downHandler = (e: PointerEvent) => {
      if (e.button !== 0 && e.pointerType === "mouse") return;
      if (phaseRef.current !== "live" || mode === "emerge" || down) return;
      // 움직이는 누비를 다시 잡으면 그 위치에서 마우스에 붙는다.
      if (mode === "fling" || mode === "settle") {
        vel = { x: 0, y: 0 };
        setMode("idle", performance.now());
      }
      down = {
        id: e.pointerId,
        start: { x: e.clientX, y: e.clientY },
        offset: { x: e.clientX - pos.x, y: e.clientY - pos.y },
        samples: [{ x: e.clientX, y: e.clientY, t: performance.now() }],
        moved: false,
      };
      if (!compact) box.setPointerCapture?.(e.pointerId);
    };
    const onResize = () => {
      const was = compact;
      compact = mediaQuery("(max-width: 640px), (pointer: coarse)");
      size = sizeOf();
      view = viewport();
      box.style.width = box.style.height = `${size}px`;
      if (was !== compact) pos = home();
      else if (compact) pos = home();
      else pos = clampTo(pos, area());
    };
    const mm = window.matchMedia("(prefers-reduced-motion: reduce)");
    const onMotion = () => (reduced = mm.matches);
    box.style.width = box.style.height = `${size}px`;
    box.addEventListener("pointerdown", downHandler);
    window.addEventListener("pointermove", onPointerMove);
    window.addEventListener("pointerup", onPointerUp);
    window.addEventListener("pointercancel", onPointerUp);
    window.addEventListener("resize", onResize);
    window.visualViewport?.addEventListener("resize", onResize);
    window.visualViewport?.addEventListener("scroll", onResize);
    mm.addEventListener("change", onMotion);
    onResize();
    frame = requestAnimationFrame(tick);
    return () => {
      cancelAnimationFrame(frame);
      unsub();
      api.current = null;
      box.removeEventListener("pointerdown", downHandler);
      window.removeEventListener("pointermove", onPointerMove);
      window.removeEventListener("pointerup", onPointerUp);
      window.removeEventListener("pointercancel", onPointerUp);
      window.removeEventListener("resize", onResize);
      window.visualViewport?.removeEventListener("resize", onResize);
      window.visualViewport?.removeEventListener("scroll", onResize);
      mm.removeEventListener("change", onMotion);
    };
  }, [setLeaving]);

  const keyDown = (e: ReactKeyboardEvent) => {
    if (e.key === "Enter" || e.key === " ") {
      e.preventDefault();
      store.click();
      openChat();
    } else if (e.key === "Escape" && chatOpen) collapse();
  };

  const showPanel = (chatOpen || phase === "farewell") && phase !== "swim";
  return createPortal(
    <>
      <NubiWelcome />
      <div
        ref={wrap}
        role="button"
        tabIndex={phase === "live" ? 0 : -1}
        aria-label="누비. 눌러서 WEBTER 안내 받기"
        aria-haspopup="dialog"
        aria-expanded={chatOpen}
        onKeyDown={keyDown}
        data-component="nubi"
        className="fixed top-0 left-0 z-50 cursor-grab touch-none outline-offset-4 select-none focus-visible:outline-2 focus-visible:outline-navy active:cursor-grabbing"
        style={{
          width: 104,
          height: 104,
          willChange: "transform",
          transformOrigin: "0 0",
          opacity: 0,
        }}
      >
        <NubiFigure />
      </div>
      {showPanel && (
        <NubiChatPanel
          panelRef={panel}
          messages={s.messages}
          pending={s.pending}
          availability={s.availability}
          remaining={s.remaining}
          angry={isAngry(s.anger)}
          farewell={phase === "farewell" ? FAREWELL : null}
          onSend={(text) => store.send(text)}
          onRetry={() => store.retry()}
          onCollapse={collapse}
          onHide={hide}
        />
      )}
    </>,
    document.body,
  );
}
