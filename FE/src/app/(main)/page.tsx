import type { Metadata } from "next";
import { JsonLd } from "@/components/seo/JsonLd";
import { homeLd } from "@/lib/jsonLd";
import { robotsMeta } from "@/lib/seo";
import {
  SITE_DESCRIPTION,
  SITE_TITLE,
  shareMetadata,
} from "@/lib/shareMetadata";
import { HomeScreen } from "./_components/HomeScreen";

/** 운영 홈. 제목은 이미 WEBTER 를 포함하므로 접미사 없이 그대로 쓰고, 대표 주소는 `/` 이다 */
export const metadata: Metadata = {
  title: { absolute: SITE_TITLE },
  description: SITE_DESCRIPTION,
  robots: robotsMeta(true),
  ...shareMetadata({
    title: SITE_TITLE,
    description: SITE_DESCRIPTION,
    path: "/",
  }),
};

export default function HomePage() {
  return (
    <>
      <JsonLd data={homeLd(SITE_DESCRIPTION)} />
      <HomeScreen />
    </>
  );
}
