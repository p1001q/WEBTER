import QRCode from "qrcode";
import { BRAND_MINI, loadBrandImage } from "@/lib/brand";

const SIZE = 1024;

/** 로고가 QR 한 변에서 차지하는 가로 비율. 오류 정정 H(약 30%) 안에서 읽히도록 면적을 약 9% 이하로 둔다 */
const LOGO_WIDTH_RATIO = 0.3;

/** 투명 여백을 뺀 실제 로고 영역 */
function contentBox(image: HTMLImageElement) {
  const w = image.naturalWidth || image.width;
  const h = image.naturalHeight || image.height;
  const probe = document.createElement("canvas");
  probe.width = w;
  probe.height = h;
  const g = probe.getContext("2d");
  if (!g) return { x: 0, y: 0, w, h };
  g.drawImage(image, 0, 0);
  const data = g.getImageData(0, 0, w, h).data;
  let left = w,
    top = h,
    right = -1,
    bottom = -1;
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++)
      if (data[(y * w + x) * 4 + 3] >= 64) {
        left = Math.min(left, x);
        right = Math.max(right, x);
        top = Math.min(top, y);
        bottom = Math.max(bottom, y);
      }
  if (right < left) return { x: 0, y: 0, w, h };
  return { x: left, y: top, w: right - left + 1, h: bottom - top + 1 };
}

/**
 * 주소를 담은 QR 코드를 PNG(1024×1024, 흰 배경)로 만들고 가운데에 WT. 미니 로고를 넣는다.
 * 로고는 둥근 판 없이, QR 칸 단위로 비운 사각형 영역을 가득 채운다. 서버에 저장하지 않고 브라우저에서 즉시 만든다.
 * 오류 정정은 H(약 30%)이고 비우는 영역은 한 변의 약 30%×로고 비율이다.
 */
export async function makeQrPng(url: string): Promise<Blob> {
  const canvas = document.createElement("canvas");
  const margin = 4;
  await QRCode.toCanvas(canvas, url, {
    width: SIZE,
    margin,
    errorCorrectionLevel: "H",
    color: { dark: "#16161a", light: "#ffffff" },
  });
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas unavailable");
  const logo = await loadBrandImage(BRAND_MINI.src);
  const box = contentBox(logo);
  const modules = QRCode.create(url, { errorCorrectionLevel: "H" }).modules
    .size;
  const cell = SIZE / (modules + margin * 2);
  // 로고 영역을 QR 칸 경계에 맞춰 키워, 칸이 반쯤 잘려 남지 않게 한다
  const cols = Math.max(1, Math.round((SIZE * LOGO_WIDTH_RATIO) / cell));
  const rows = Math.max(1, Math.round((cols * box.h) / box.w));
  const x = Math.round((SIZE - cols * cell) / 2 / cell) * cell;
  const y = Math.round((SIZE - rows * cell) / 2 / cell) * cell;
  const w = cols * cell;
  const h = rows * cell;
  ctx.fillStyle = "#ffffff";
  ctx.fillRect(x, y, w, h);
  // 영역을 가로세로 모두 가득 채운다(칸 맞춤으로 생기는 아주 작은 비율 차이는 허용)
  ctx.drawImage(logo, box.x, box.y, box.w, box.h, x, y, w, h);
  return await new Promise<Blob>((resolve, reject) =>
    canvas.toBlob(
      (b) => (b ? resolve(b) : reject(new Error("toBlob failed"))),
      "image/png",
    ),
  );
}
