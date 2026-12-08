import { NUBI_ASSETS } from "./nubiAssets";

/** 앱 렌더링과 별개로 proxy에서 바로 반환하는 점검 문서. */
export const MAINTENANCE_HTML = `<!doctype html>
<html lang="ko">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <meta name="robots" content="noindex, nofollow" />
    <title>웹터를 점검하고 있어요 | WEBTER</title>
    <link rel="stylesheet" href="/status/status.css" />
  </head>
  <body>
    <main>
      <picture>
        <source
          media="(prefers-reduced-motion: reduce)"
          srcset="${NUBI_ASSETS.maintenance.still}"
          type="image/webp"
        />
        <img
          src="${NUBI_ASSETS.maintenance.motion}"
          alt=""
          aria-hidden="true"
          width="256"
          height="256"
          decoding="async"
        />
      </picture>
      <h1>웹터를 점검하고 있어요</h1>
      <p>점검이 끝나면 다시 이용할 수 있어요. 잠시 뒤에 다시 접속해 주세요.</p>
      <a href="/">다시 확인하기</a>
    </main>
  </body>
</html>
`;
