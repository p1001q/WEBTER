import { createRequire } from "node:module";
import { copyFile, readFile, rename } from "node:fs/promises";
import { createHash } from "node:crypto";
import { fileURLToPath } from "node:url";
import { resolve, sep } from "node:path";

const require = createRequire(import.meta.url);
const sharp = createRequire(require.resolve("next/package.json"))("sharp");
// 누비의 앞머리·꼬리와 주둥이에서 추출한 sRGB 색상.
const gold = [243, 184, 0];
const mouth = [214, 131, 3];
const background = [249, 247, 243];
// 디렉터리를 지정하면 원본 해상도의 자산 4종만 보정한다.
const assetsOnlyDir = process.argv[2];
const dir = assetsOnlyDir
  ? `${resolve(assetsOnlyDir)}${sep}`
  : fileURLToPath(new URL("../public/brand/", import.meta.url));

function colored(data, i) {
  const [r, g, b, a] = data.subarray(i, i + 4);
  return a > 8 && r > 180 && g > 85 && r > g * 1.08 && g > b + 35;
}

for (const name of [
  "webter.png",
  "webter-background.png",
  "webter-mini.png",
  "webter-mini-background.png",
]) {
  const mini = name.includes("mini");
  const opaque = name.includes("background");
  const input = `${dir}${name}`;
  const { data, info } = await sharp(input)
    .toColourspace("srgb")
    .ensureAlpha()
    .raw()
    .toBuffer({ resolveWithObject: true });
  const columns = [];
  // 오른쪽의 기존 마침표와 TER는 색상 보정 대상에서 제외한다.
  const limit = Math.floor(info.width * (mini ? 0.6 : 0.75));
  for (let x = 0; x < limit; x++) {
    let count = 0;
    for (let y = 0; y < info.height; y++) {
      const i = (y * info.width + x) * 4;
      if (data[i + 3] >= 128 && colored(data, i)) count++;
    }
    columns.push(count > 3);
  }
  const runs = [];
  for (let x = 0; x < columns.length; x++) {
    if (!columns[x]) continue;
    const left = x;
    while (columns[x + 1]) x++;
    runs.push([left, x]);
  }
  if (runs.length !== (mini ? 1 : 3))
    throw new Error(`${name}: W·E·B 영역을 구분하지 못했습니다.`);
  let changed = 0;
  runs.forEach(([left, right], letter) => {
    const target = !mini && letter === 1 ? mouth : gold;
    for (let y = 0; y < info.height; y++) {
      for (let x = left; x <= right; x++) {
        const i = (y * info.width + x) * 4;
        if (!colored(data, i)) continue;
        // 투명 자산의 알파와 배경 있는 자산의 경계 픽셀 혼합을 보존한다.
        let coverage = opaque
          ? Math.min(
              1,
              (background[2] - data[i + 2]) / (background[2] - target[2]),
            )
          : 1;
        if (coverage > 0.98) coverage = 1;
        for (let c = 0; c < 3; c++)
          data[i + c] = Math.round(
            target[c] * coverage + background[c] * (1 - coverage),
          );
        changed++;
      }
    }
  });
  const temp = `${input}.tmp`;
  const output = sharp(data, { raw: info });
  if (opaque) output.removeAlpha();
  await output
    .png({ compressionLevel: 9, adaptiveFiltering: true })
    .toFile(temp);
  await rename(temp, input);
  console.log(`${name}: ${changed} pixels, regions ${JSON.stringify(runs)}`);
}

if (!assetsOnlyDir) {
  await import("./build-brand-assets.mjs");
  // next/image의 로컬 쿼리 제한을 유지하면서 변경된 색상의 캐시를 분리한다.
  for (const name of ["webter-wordmark", "webter-mini"]) {
    const input = `${dir}${name}.png`;
    const hash = createHash("sha256")
      .update(await readFile(input))
      .digest("hex")
      .slice(0, 10);
    const versioned = `${name}.${hash}.png`;
    await copyFile(input, `${dir}${versioned}`);
    console.log(`versioned: /brand/${versioned}`);
  }
}
