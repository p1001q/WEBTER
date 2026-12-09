import { BODY_TO, EYE_L, EYE_R } from "@/lib/nubi/shapes";

export type Face = "normal" | "grabbed" | "angry";
export interface Pose {
  /** 몸 늘어남(방향 각도, 가로·세로 배율) */
  squash: { sx: number; sy: number; angle: number };
  /** 둥둥 떠 있는 위·아래 이동(SVG 단위) */
  lift: number;
  /** 앞머리가 몸 움직임에 늦게 따라오는 정도(SVG 단위) */
  hair: { x: number; y: number };
  /** 꼬리 흔들림(도) */
  tail: number;
  /** 입 세로 배율 */
  mouth: number;
  /** 시선(-1~1) */
  gaze: { x: number; y: number };
  face: Face;
  /** 눈 깜빡임 0(뜸)~1(감음) */
  blink: number;
  /** 붉은 정도 0~1 */
  heat: number;
}

export const REST: Pose = {
  squash: { sx: 1, sy: 1, angle: 0 },
  lift: 0,
  hair: { x: 0, y: 0 },
  tail: 0,
  mouth: 1,
  gaze: { x: 0, y: 0 },
  face: "normal",
  blink: 0,
  heat: 0,
};

const GAZE_X = 22;
const GAZE_Y = 16;
const TAIL_ROOT = { x: 745, y: 365 };

/** 두 색(#rrggbb)을 t(0~1)만큼 섞는다 */
function mixHex(a: string, b: string, t: number): string {
  const ch = (h: string, i: number) =>
    parseInt(h.slice(1 + i * 2, 3 + i * 2), 16);
  const m = (i: number) =>
    Math.round(ch(a, i) + (ch(b, i) - ch(a, i)) * t)
      .toString(16)
      .padStart(2, "0");
  return `#${m(0)}${m(1)}${m(2)}`;
}

/** 누비 SVG 의 부분을 찾아 두고 자세(Pose)를 속성으로 반영하는 함수를 돌려준다. */
export function createRig(svg: SVGSVGElement) {
  const q = (sel: string) => svg.querySelector<SVGElement>(sel);
  const qa = (sel: string) => Array.from(svg.querySelectorAll<SVGElement>(sel));
  const body = q('[data-part="body"]');
  const tail = q('[data-part="tail"]');
  const hair = q('[data-part="hair"]');
  const mouth = q('[data-part="mouth"]');
  const mouthInk = q('[data-part="mouth-ink"]');
  const face = q('[data-part="face"]');
  const eyes = (["l", "r"] as const).map((s) => {
    const g = q(`[data-part="eye-${s}"]`);
    return {
      g,
      dot: g?.querySelector<SVGElement>('[data-part="dot"]'),
      chevron: g?.querySelector<SVGElement>('[data-part="chevron"]'),
      dash: g?.querySelector<SVGElement>('[data-part="dash"]'),
      base: s === "l" ? EYE_L : EYE_R,
    };
  });
  const heats = qa('[data-part="heat"]');
  const cx = BODY_TO.cx;
  const cy = BODY_TO.cy;
  let last = "";

  return function apply(p: Pose) {
    const key = JSON.stringify(p);
    if (key === last) return;
    last = key;
    // 화났을 때(눈이 ㅡㅡ)는 마우스를 따라가지 않고 제자리에 둔다
    const gaze = p.face === "angry" ? { x: 0, y: 0 } : p.gaze;
    const { sx, sy, angle } = p.squash;
    // 몸은 바닥(아래쪽)을 기준으로 눌리고 늘어난다
    const squash = `translate(${cx} ${cy + BODY_TO.r * 0.6}) rotate(${angle}) scale(${sx} ${sy}) rotate(${-angle}) translate(${-cx} ${-(cy + BODY_TO.r * 0.6)})`;
    const lift = `translate(0 ${p.lift})`;
    body?.setAttribute("transform", `${lift} ${squash}`);
    face?.setAttribute(
      "transform",
      `${lift} ${squash} translate(${gaze.x * 7} ${gaze.y * 5})`,
    );
    hair?.setAttribute(
      "transform",
      `${lift} ${squash} translate(${p.hair.x} ${p.hair.y})`,
    );
    tail?.setAttribute(
      "transform",
      `${lift} ${squash} rotate(${p.tail} ${TAIL_ROOT.x} ${TAIL_ROOT.y})`,
    );
    const mouthTransform = `translate(580 414) scale(1 ${p.mouth}) translate(-580 -414)`;
    mouth?.setAttribute("transform", mouthTransform);
    mouthInk?.setAttribute("transform", mouthTransform);
    // 붉어질수록 눈·입을 까맣게 해서 붉은 몸 위에서도 또렷하게 보이게 한다
    // 몸이 꽤 붉어진 뒤(heat 0.5 이상)부터 서서히 짙어지고, 가장 짙어도 검정이 아니라 진한 갈색이다
    const dark = Math.min(1, Math.max(0, (p.heat - 0.5) / 0.5));
    const eyeInk = mixHex("#cf7f00", "#4a2810", dark);
    mouthInk?.setAttribute("opacity", String(dark * 0.9));
    eyes.forEach((e) => {
      e.g?.setAttribute(
        "transform",
        `translate(${e.base.cx + gaze.x * GAZE_X} ${e.base.cy + gaze.y * GAZE_Y})`,
      );
      const open = p.face === "normal";
      e.dot?.setAttribute("fill", eyeInk);
      e.chevron?.setAttribute("stroke", eyeInk);
      e.dash?.setAttribute("stroke", eyeInk);
      e.dot?.setAttribute("opacity", open ? "1" : "0");
      e.dot?.setAttribute(
        "ry",
        String(Math.max(1.5, e.base.r * (1 - p.blink))),
      );
      e.chevron?.setAttribute("opacity", p.face === "grabbed" ? "1" : "0");
      e.dash?.setAttribute("opacity", p.face === "angry" ? "1" : "0");
    });
    heats.forEach((h) =>
      h.setAttribute("opacity", String(Math.min(0.62, p.heat * 0.62))),
    );
  };
}
