"use client";

import { Nubi } from "@/components/ui/Nubi";

/** 루트 layout 오류에서도 전역 CSS·앱 provider 없이 복구 안내를 보여준다. */
export default function GlobalError({
  reset,
}: {
  error: Error;
  reset: () => void;
}) {
  return (
    <html lang="ko">
      <body
        style={{
          fontFamily: "sans-serif",
          textAlign: "center",
          padding: "32px 16px",
          background: "#f7f5ef",
          color: "#232a32",
        }}
      >
        <Nubi variant="error" />
        <h1>문제가 생겼어요</h1>
        <p>잠시 뒤에 다시 시도해 주세요.</p>
        <button onClick={reset}>다시 시도</button>
      </body>
    </html>
  );
}
