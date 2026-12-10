/** 컬렉션 대표 이미지 비율(가로:세로 = 16:7) */
export const COVER_RATIO = 16 / 7;
const COVER_WIDTH = 1600;
/** 전체 보이기에서 남는 자리를 채우는 색 */
export const COVER_BG = "#f4f2ec";

export type CoverFit = "cover" | "contain";
/** 위치는 0~1. 0.5가 가운데다 */
export type CoverPos = { x: number; y: number };

const clamp = (v: number) => Math.min(1, Math.max(0, v));

/**
 * 꽉 채우기에서 드래그한 만큼 위치를 옮긴다. 상자보다 넘치는 길이가 없는 방향은 그대로 둔다.
 * `dx`·`dy` 는 화면 픽셀, 이미지는 오른쪽으로 끌면 왼쪽 부분이 보인다.
 */
export function movePos(
  pos: CoverPos,
  dx: number,
  dy: number,
  img: { w: number; h: number },
  box: { w: number; h: number },
): CoverPos {
  const s = Math.max(box.w / img.w, box.h / img.h);
  const overX = img.w * s - box.w;
  const overY = img.h * s - box.h;
  return {
    x: overX > 0.5 ? clamp(pos.x - dx / overX) : pos.x,
    y: overY > 0.5 ? clamp(pos.y - dy / overY) : pos.y,
  };
}

/** 미리보기와 같은 결과로 16:7 이미지를 만든다(WebP 데이터 주소) */
export function bakeCover(
  src: string,
  fit: CoverFit,
  pos: CoverPos,
): Promise<string> {
  return new Promise((resolve, reject) => {
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.onerror = () => reject(new Error("image load failed"));
    image.onload = () => {
      const w = image.naturalWidth || image.width;
      const h = image.naturalHeight || image.height;
      const outW = COVER_WIDTH;
      const outH = Math.round(outW / COVER_RATIO);
      const canvas = document.createElement("canvas");
      canvas.width = outW;
      canvas.height = outH;
      const ctx = canvas.getContext("2d");
      if (!ctx) return reject(new Error("canvas unavailable"));
      if (fit === "cover") {
        const wide = w / h > COVER_RATIO;
        const cw = wide ? h * COVER_RATIO : w;
        const ch = wide ? h : w / COVER_RATIO;
        ctx.drawImage(
          image,
          (w - cw) * pos.x,
          (h - ch) * pos.y,
          cw,
          ch,
          0,
          0,
          outW,
          outH,
        );
      } else {
        ctx.fillStyle = COVER_BG;
        ctx.fillRect(0, 0, outW, outH);
        const s = Math.min(outW / w, outH / h);
        const dw = w * s;
        const dh = h * s;
        ctx.drawImage(image, (outW - dw) / 2, (outH - dh) / 2, dw, dh);
      }
      try {
        resolve(canvas.toDataURL("image/webp", 0.88));
      } catch (e) {
        reject(e);
      }
    };
    image.src = src;
  });
}
