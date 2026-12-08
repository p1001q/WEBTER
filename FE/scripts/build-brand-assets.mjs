import { mkdir, writeFile } from "node:fs/promises";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const sharp = createRequire(require.resolve("next/package.json"))("sharp");
const publicDir = fileURLToPath(new URL("../public/", import.meta.url));
const brandDir = `${publicDir}brand/`;
const png = { compressionLevel: 9, adaptiveFiltering: true };

async function contentBounds(input, transparent) {
  const { data, info } = await sharp(input)
    .ensureAlpha()
    .raw()
    .toBuffer({ resolveWithObject: true });
  let left = info.width,
    top = info.height,
    right = 0,
    bottom = 0;
  for (let y = 0; y < info.height; y++) {
    for (let x = 0; x < info.width; x++) {
      const i = (y * info.width + x) * 4;
      const visible = transparent
        ? data[i + 3] >= 128
        : Math.max(...[0, 1, 2].map((c) => Math.abs(data[i + c] - data[c]))) >
          32;
      if (!visible) continue;
      left = Math.min(left, x);
      top = Math.min(top, y);
      right = Math.max(right, x);
      bottom = Math.max(bottom, y);
    }
  }
  if (left > right || top > bottom)
    throw new Error("로고 영역을 찾지 못했습니다.");
  return { left, top, width: right - left + 1, height: bottom - top + 1 };
}

// 원본 4종은 유지하고, 화면용 로고는 투명 여백을 잘라 실제 표시 크기를 확보한다.
const wordmark = `${brandDir}webter.png`;
await mkdir(brandDir, { recursive: true });
const result = await sharp(wordmark)
  .extract(await contentBounds(wordmark, true))
  .png(png)
  .toFile(`${brandDir}webter-wordmark.png`);
console.log(`wordmark: ${result.width}×${result.height}, ${result.size} bytes`);

const mini = `${brandDir}webter-mini-background.png`;
const cropped = await sharp(mini)
  .extract(await contentBounds(mini, false))
  .toBuffer();
const background = { r: 249, g: 247, b: 243, alpha: 1 };
async function icon(size) {
  const inset = Math.max(1, Math.round(size * 0.06));
  const logo = await sharp(cropped)
    .resize(size - inset * 2, size - inset * 2, { fit: "inside" })
    .toBuffer();
  return sharp({
    create: { width: size, height: size, channels: 4, background },
  })
    .composite([{ input: logo, gravity: "centre" }])
    .png(png)
    .toBuffer();
}

await writeFile(`${publicDir}icon.png`, await icon(192));
await writeFile(`${publicDir}apple-icon.png`, await icon(180));

// ICO 디렉터리에 각 해상도의 PNG를 넣어 16·32·48px 아이콘을 제공한다.
const sizes = [16, 32, 48];
const images = await Promise.all(sizes.map(icon));
const header = Buffer.alloc(6 + sizes.length * 16);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(sizes.length, 4);
let offset = header.length;
images.forEach((image, index) => {
  const i = 6 + index * 16;
  header[i] = header[i + 1] = sizes[index];
  header.writeUInt16LE(1, i + 4);
  header.writeUInt16LE(32, i + 6);
  header.writeUInt32LE(image.length, i + 8);
  header.writeUInt32LE(offset, i + 12);
  offset += image.length;
});
await writeFile(`${publicDir}favicon.ico`, Buffer.concat([header, ...images]));
console.log("icons: 16/32/48px ICO, 192px PNG, 180px Apple PNG");
