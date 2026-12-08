"use client";

import { useRouter } from "next/navigation";
import { useWtSession } from "@/providers/context";

/**
 * 푸터의 문의 이메일. 운영진 계정으로 로그인한 경우에만 더블 클릭으로 운영진 페이지에 들어간다.
 * 화면 진입 편의 기능이며, 운영진 페이지와 API 의 서버 권한 검사는 그대로 유지된다.
 */
export function FooterContact({ email }: { email: string }) {
  const wt = useWtSession();
  const router = useRouter();
  const admin = wt.sessionReady && wt.me?.role === "ADMIN";
  return (
    <div>
      비즈니스 문의{" "}
      <span
        className="font-mono"
        onDoubleClick={admin ? () => router.push("/admin") : undefined}
      >
        {email}
      </span>
    </div>
  );
}
