import { makeQrPng } from "@/lib/qrImage";

/** 기본 SNS 홍보 이미지 규격(Q271): 정사각형 1:1, 스토리형 9:16. 규격마다 고정 템플릿 1종이며 자유 편집은 없다(Q273·Q276). */
export type PromoFormat = "square" | "story";

export interface Rect {
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface PromoLayout {
  width: number;
  height: number;
  logo: { x: number; y: number; size: number };
  thumb: Rect;
  name: { x: number; y: number; maxWidth: number; size: number; lines: number };
  tagline: {
    x: number;
    y: number;
    maxWidth: number;
    size: number;
    lines: number;
  };
  /** QR 코드가 그려지는 정사각형(흰 카드 안쪽). 여백(quiet zone)은 QR 코드 이미지에 이미 들어 있다 */
  qr: Rect;
  qrCard: Rect;
  caption: { x: number; y: number; size: number; align: "left" | "center" };
}

const LAYOUTS: Record<PromoFormat, PromoLayout> = {
  square: {
    width: 1080,
    height: 1080,
    logo: { x: 60, y: 84, size: 44 },
    thumb: { x: 60, y: 130, w: 960, h: 420 },
    name: { x: 60, y: 620, maxWidth: 560, size: 58, lines: 2 },
    tagline: { x: 60, y: 760, maxWidth: 560, size: 32, lines: 3 },
    qrCard: { x: 660, y: 570, w: 360, h: 440 },
    qr: { x: 670, y: 580, w: 340, h: 340 },
    caption: { x: 840, y: 970, size: 26, align: "center" },
  },
  story: {
    width: 1080,
    height: 1920,
    logo: { x: 90, y: 150, size: 52 },
    thumb: { x: 90, y: 230, w: 900, h: 720 },
    name: { x: 90, y: 1070, maxWidth: 900, size: 68, lines: 2 },
    tagline: { x: 90, y: 1230, maxWidth: 900, size: 38, lines: 3 },
    qrCard: { x: 290, y: 1380, w: 500, h: 520 },
    qr: { x: 320, y: 1400, w: 440, h: 440 },
    caption: { x: 540, y: 1880, size: 30, align: "center" },
  },
};

export function promoLayout(format: PromoFormat): PromoLayout {
  return LAYOUTS[format];
}

export const PROMO_FORMATS: { value: PromoFormat; label: string }[] = [
  { value: "square", label: "정사각형 1:1 (1080×1080)" },
  { value: "story", label: "스토리 9:16 (1080×1920)" },
];

/** 폭 안에서 글자 단위로 줄을 나눈다. 줄 수를 넘으면 마지막 줄을 …으로 줄인다 */
export function wrapLines(
  measure: (text: string) => number,
  text: string,
  maxWidth: number,
  maxLines: number,
): string[] {
  const chars = Array.from(text.replace(/\s+/g, " ").trim());
  const lines: string[] = [];
  let cur = "";
  let i = 0;
  for (; i < chars.length; i++) {
    const next = cur + chars[i];
    if (measure(next) > maxWidth && cur) {
      if (lines.length === maxLines - 1) break;
      lines.push(cur.trimEnd());
      cur = chars[i] === " " ? "" : chars[i];
    } else cur = next;
  }
  if (i < chars.length) {
    let last = cur;
    while (last && measure(`${last}…`) > maxWidth) last = last.slice(0, -1);
    lines.push(`${last.trimEnd()}…`);
  } else if (cur) lines.push(cur.trimEnd());
  return lines.slice(0, maxLines);
}

export interface PromoContent {
  name: string;
  tagline: string;
  /** 서비스 썸네일 주소. 없거나 불러오지 못하면 기본 배경을 쓴다 */
  thumbUrl: string | null;
  /** QR 코드 에 담을 주소(기본 공유 QR 코드 주소 또는 자신의 캠페인 QR 코드 주소) */
  qrUrl: string;
}

const FONT =
  "system-ui, -apple-system, 'Pretendard', 'Noto Sans KR', sans-serif";

function loadImage(src: string, cors: boolean): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    if (cors) img.crossOrigin = "anonymous";
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error("image load failed"));
    img.src = src;
  });
}

function coverRect(iw: number, ih: number, box: Rect) {
  const scale = Math.max(box.w / iw, box.h / ih);
  const w = iw * scale;
  const h = ih * scale;
  return { x: box.x + (box.w - w) / 2, y: box.y + (box.h - h) / 2, w, h };
}

/**
 * 브라우저에서 홍보 이미지를 PNG 로 만든다(서버 저장 없음). 썸네일을 CORS 로 불러오지 못하면 캔버스가 오염되므로
 * 기본 배경으로 대체하고 usedThumb 를 false 로 알린다.
 */
export async function makePromoPng(
  format: PromoFormat,
  content: PromoContent,
): Promise<{ blob: Blob; usedThumb: boolean }> {
  const L = promoLayout(format);
  const canvas = document.createElement("canvas");
  canvas.width = L.width;
  canvas.height = L.height;
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas unavailable");
  ctx.fillStyle = "#f5f6f8";
  ctx.fillRect(0, 0, L.width, L.height);

  // 로고
  ctx.textBaseline = "alphabetic";
  ctx.font = `800 ${L.logo.size}px ${FONT}`;
  const web = ctx.measureText("WEB").width;
  ctx.fillStyle = "#16161a";
  ctx.fillText("WEB", L.logo.x, L.logo.y);
  ctx.font = `500 ${L.logo.size}px ${FONT}`;
  ctx.fillStyle = "#2f4a8a";
  ctx.fillText("TER", L.logo.x + web, L.logo.y);

  // 썸네일(없으면 기본 배경)
  ctx.save();
  ctx.beginPath();
  ctx.roundRect(L.thumb.x, L.thumb.y, L.thumb.w, L.thumb.h, 28);
  ctx.clip();
  ctx.fillStyle = "#dfe4f0";
  ctx.fillRect(L.thumb.x, L.thumb.y, L.thumb.w, L.thumb.h);
  let usedThumb = false;
  if (content.thumbUrl) {
    try {
      const img = await loadImage(content.thumbUrl, true);
      const r = coverRect(img.naturalWidth, img.naturalHeight, L.thumb);
      ctx.drawImage(img, r.x, r.y, r.w, r.h);
      usedThumb = true;
    } catch {
      usedThumb = false;
    }
  }
  if (!usedThumb) {
    ctx.fillStyle = "#2f4a8a";
    ctx.font = `800 ${Math.round(L.thumb.h / 3)}px ${FONT}`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(
      Array.from(content.name)[0] ?? "W",
      L.thumb.x + L.thumb.w / 2,
      L.thumb.y + L.thumb.h / 2,
    );
  }
  ctx.restore();

  // 서비스명·소개
  ctx.textAlign = "left";
  ctx.textBaseline = "alphabetic";
  const draw = (
    spec: {
      x: number;
      y: number;
      maxWidth: number;
      size: number;
      lines: number;
    },
    text: string,
    weight: number,
    color: string,
  ) => {
    ctx.font = `${weight} ${spec.size}px ${FONT}`;
    ctx.fillStyle = color;
    const lines = wrapLines(
      (t) => ctx.measureText(t).width,
      text,
      spec.maxWidth,
      spec.lines,
    );
    lines.forEach((line, i) =>
      ctx.fillText(line, spec.x, spec.y + i * Math.round(spec.size * 1.3)),
    );
  };
  draw(L.name, content.name, 800, "#16161a");
  draw(L.tagline, content.tagline, 500, "#5b6070");

  // QR 코드 카드: 실제 스캔 가능한 QR 코드를 그대로(리샘플 없이 정수 배율에 가깝게) 그린다
  ctx.fillStyle = "#ffffff";
  ctx.beginPath();
  ctx.roundRect(L.qrCard.x, L.qrCard.y, L.qrCard.w, L.qrCard.h, 24);
  ctx.fill();
  const qr = await loadImage(
    URL.createObjectURL(await makeQrPng(content.qrUrl)),
    false,
  );
  URL.revokeObjectURL(qr.src);
  ctx.imageSmoothingEnabled = false;
  ctx.drawImage(qr, L.qr.x, L.qr.y, L.qr.w, L.qr.h);
  ctx.imageSmoothingEnabled = true;
  ctx.fillStyle = "#5b6070";
  ctx.font = `600 ${L.caption.size}px ${FONT}`;
  ctx.textAlign = L.caption.align;
  ctx.fillText("스캔해서 보기", L.caption.x, L.caption.y);

  const blob = await new Promise<Blob>((resolve, reject) =>
    canvas.toBlob(
      (b) => (b ? resolve(b) : reject(new Error("toBlob failed"))),
      "image/png",
    ),
  );
  return { blob, usedThumb };
}
