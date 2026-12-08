/** 누비 기반 공통 로고. 화면·홍보 이미지에서 같은 원본과 비율을 사용한다. */
export const BRAND_WORDMARK = {
  src: "/brand/webter-wordmark.d2117c5774.png",
  width: 918,
  height: 172,
} as const;

export const BRAND_MINI = {
  src: "/brand/webter-mini.2c85c2ff10.png",
  width: 512,
  height: 512,
} as const;

/** 캔버스에서도 화면과 같은 로고를 비율을 유지해 그린다. */
export function loadBrandImage(
  src: string = BRAND_WORDMARK.src,
): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error("로고를 불러오지 못했습니다."));
    image.src = src;
  });
}
