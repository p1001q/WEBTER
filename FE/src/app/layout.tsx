import type { Metadata } from "next";
import type { ReactNode } from "react";
import { connection } from "next/server";
import "pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css";
import "@fontsource/jetbrains-mono/400.css";
import "@fontsource/jetbrains-mono/500.css";
import "@fontsource/jetbrains-mono/700.css";
import "./globals.css";
import { SITE_URL } from "@/lib/site";
import { indexingAllowed } from "@/lib/seo";
import {
  SITE_NAME,
  SITE_DESCRIPTION,
  SITE_TITLE,
  shareMetadata,
} from "@/lib/shareMetadata";

export const metadata: Metadata = {
  ...(SITE_URL ? { metadataBase: SITE_URL } : {}),
  // 운영 origin 외(Preview·개발·QA)는 모든 페이지를 색인하지 않는다. 개별 페이지가 robots 를 정하면 같은 판정(robotsMeta)을 쓴다
  ...(indexingAllowed() ? {} : { robots: { index: false, follow: true } }),
  title: {
    default: SITE_TITLE,
    template: "%s | WEBTER",
  },
  applicationName: SITE_NAME,
  icons: {
    icon: [
      {
        url: "/favicon.ico?v=nubi-colors-20261208",
        sizes: "16x16 32x32 48x48",
        type: "image/x-icon",
      },
      {
        url: "/icon.png?v=nubi-colors-20261208",
        sizes: "192x192",
        type: "image/png",
      },
    ],
    apple: [
      {
        url: "/apple-icon.png?v=nubi-colors-20261208",
        sizes: "180x180",
        type: "image/png",
      },
    ],
  },
  description: SITE_DESCRIPTION,
  ...(process.env.GOOGLE_SITE_VERIFICATION
    ? { verification: { google: process.env.GOOGLE_SITE_VERIFICATION } }
    : {}),
  ...shareMetadata({ title: SITE_TITLE, description: SITE_DESCRIPTION }),
};

export default async function RootLayout({
  children,
}: {
  children: ReactNode;
}) {
  // 요청별 nonce가 정적 HTML·공유 캐시에 재사용되지 않도록 요청 시 렌더링한다.
  await connection();
  return (
    <html lang="ko">
      <body data-clarity-mask="true">{children}</body>
    </html>
  );
}
