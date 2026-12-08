/** 카드 썸네일 비율(가로:세로 = 16:10) */
export const THUMB_RATIO = 16 / 10;
const THUMB_WIDTH = 1280;

/** 원본에서 카드 비율로 가운데를 기준으로 자를 영역(꽉 채우기) */
export function coverRect(width: number, height: number, ratio = THUMB_RATIO) {
  const wide = width / height > ratio;
  const w = wide ? Math.round(height * ratio) : width;
  const h = wide ? height : Math.round(width / ratio);
  return {
    x: Math.round((width - w) / 2),
    y: Math.round((height - h) / 2),
    w,
    h,
  };
}

function load(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error("image load failed"));
    image.src = src;
  });
}

/**
 * 미리보기 이미지로 카드 썸네일을 만든다. 미리보기가 전체 보이기로 설정돼 있어도 썸네일은 항상
 * 카드 비율로 가운데를 기준으로 잘라(꽉 채우기) WebP 데이터 주소로 돌려준다.
 */
export async function thumbFromPreview(src: string): Promise<string> {
  const image = await load(src);
  const w = image.naturalWidth || image.width;
  const h = image.naturalHeight || image.height;
  const r = coverRect(w, h);
  const outW = Math.min(THUMB_WIDTH, r.w);
  const outH = Math.round(outW / THUMB_RATIO);
  const canvas = document.createElement("canvas");
  canvas.width = outW;
  canvas.height = outH;
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas unavailable");
  ctx.drawImage(image, r.x, r.y, r.w, r.h, 0, 0, outW, outH);
  return canvas.toDataURL("image/webp", 0.85);
}
