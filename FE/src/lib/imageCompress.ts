/** 올리기 전에 이미지의 긴 변을 줄이고 WebP 로 바꿔 저장 용량을 줄인다. 서버 한도(5MB)는 줄인 파일 기준이다 */
export const MAX_EDGE = 1920;
export const WEBP_QUALITY = 0.85;
/** 이 크기 이하이고 긴 변이 MAX_EDGE 이하면 다시 압축하지 않는다(작은 파일은 화질만 나빠진다) */
export const SKIP_BYTES = 300 * 1024;

/** 프로필·팀 이미지처럼 정사각형으로 쓰는 이미지의 한 변 상한 */
export const SQUARE_EDGE = 512;

export interface CompressionPlan {
  /** true 면 원본을 그대로 쓴다 */
  skip: boolean;
  width: number;
  height: number;
  /** 원본에서 가져올 영역(정사각형 자르기면 가운데 부분). 기본은 전체 */
  crop: { x: number; y: number; w: number; h: number };
}

/**
 * 어떻게 줄일지 정한다. 긴 변이 MAX_EDGE 를 넘으면 비율을 유지해 줄이고,
 * 이미 작은 파일이거나 WebP(움직이는 이미지일 수 있다)면 건너뛴다.
 */
export function planCompression(
  width: number,
  height: number,
  size: number,
  type: string,
  square = false,
): CompressionPlan {
  const full = { x: 0, y: 0, w: width, h: height };
  if (width <= 0 || height <= 0)
    return { skip: true, width, height, crop: full };
  if (square) {
    // 정사각형으로 쓰는 이미지는 가운데를 1:1로 잘라 표시 크기에 맞춰 줄인다.
    // 이미 정사각형이고 작은 파일이면 그대로 쓴다.
    const side = Math.min(width, height);
    if (width === height && width <= SQUARE_EDGE && size <= SKIP_BYTES)
      return { skip: true, width, height, crop: full };
    const out = Math.min(side, SQUARE_EDGE);
    return {
      skip: false,
      width: out,
      height: out,
      crop: {
        x: Math.floor((width - side) / 2),
        y: Math.floor((height - side) / 2),
        w: side,
        h: side,
      },
    };
  }
  if (type === "image/webp") return { skip: true, width, height, crop: full };
  const scale = Math.min(1, MAX_EDGE / Math.max(width, height));
  if (scale === 1 && size <= SKIP_BYTES)
    return { skip: true, width, height, crop: full };
  return {
    skip: false,
    width: Math.max(1, Math.round(width * scale)),
    height: Math.max(1, Math.round(height * scale)),
    crop: full,
  };
}

/**
 * 고른 이미지를 줄여서 돌려준다. 줄이지 못하거나(브라우저 미지원·읽기 실패) 줄여도 작아지지 않으면 원본을 그대로 돌려준다.
 * 사진의 회전 정보(EXIF)는 반영해서 그린다.
 */
export async function compressImage(
  file: File,
  options: { square?: boolean } = {},
): Promise<Blob> {
  try {
    const bitmap = await createImageBitmap(file, {
      imageOrientation: "from-image",
    });
    const plan = planCompression(
      bitmap.width,
      bitmap.height,
      file.size,
      file.type,
      options.square,
    );
    if (plan.skip) {
      bitmap.close();
      return file;
    }
    const canvas = document.createElement("canvas");
    canvas.width = plan.width;
    canvas.height = plan.height;
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      bitmap.close();
      return file;
    }
    ctx.imageSmoothingQuality = "high";
    const { x, y, w, h } = plan.crop;
    ctx.drawImage(bitmap, x, y, w, h, 0, 0, plan.width, plan.height);
    bitmap.close();
    const blob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, "image/webp", WEBP_QUALITY),
    );
    // WebP 를 만들지 못하는 브라우저는 다른 형식으로 돌려주므로 원본을 쓴다.
    // 정사각형으로 잘랐다면 더 커졌더라도 잘린 결과를 쓴다.
    if (!blob || blob.type !== "image/webp") return file;
    if (!options.square && blob.size >= file.size) return file;
    return blob;
  } catch {
    return file;
  }
}
