import QRCode from "qrcode";

const SIZE = 1024;

/**
 * 주소를 담은 QR 코드를 PNG(1024×1024, 흰 배경)로 만들고 가운데에 WEBTER 로고를 넣는다.
 * 서버에 저장하지 않고 브라우저에서 즉시 만든다. 오류 정정은 H(약 30%)이고 로고는 한 변의 22% 이하다.
 */
export async function makeQrPng(url: string): Promise<Blob> {
  const canvas = document.createElement("canvas");
  await QRCode.toCanvas(canvas, url, {
    width: SIZE,
    margin: 4,
    errorCorrectionLevel: "H",
    color: { dark: "#16161a", light: "#ffffff" },
  });
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new Error("canvas unavailable");
  const box = Math.round(SIZE * 0.22);
  const x = (SIZE - box) / 2;
  ctx.fillStyle = "#ffffff";
  ctx.beginPath();
  ctx.roundRect(x, x, box, box, 28);
  ctx.fill();
  ctx.textBaseline = "middle";
  ctx.font = "800 54px system-ui, -apple-system, 'Noto Sans KR', sans-serif";
  const web = ctx.measureText("WEB").width;
  ctx.font = "500 54px system-ui, -apple-system, 'Noto Sans KR', sans-serif";
  const ter = ctx.measureText("TER").width;
  const start = (SIZE - (web + ter)) / 2;
  ctx.font = "800 54px system-ui, -apple-system, 'Noto Sans KR', sans-serif";
  ctx.fillStyle = "#16161a";
  ctx.fillText("WEB", start, SIZE / 2);
  ctx.font = "500 54px system-ui, -apple-system, 'Noto Sans KR', sans-serif";
  ctx.fillStyle = "#2f4a8a";
  ctx.fillText("TER", start + web, SIZE / 2);
  return await new Promise<Blob>((resolve, reject) =>
    canvas.toBlob(
      (b) => (b ? resolve(b) : reject(new Error("toBlob failed"))),
      "image/png",
    ),
  );
}
