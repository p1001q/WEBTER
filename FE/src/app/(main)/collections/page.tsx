import type { Metadata } from "next";
import { robotsMeta, seoTitle } from "@/lib/seo";
import { shareMetadata } from "@/lib/shareMetadata";
import { CollectionsScreen } from "./_components/CollectionsScreen";

const TITLE = "웹 서비스 컬렉션";
const DESCRIPTION =
  "주제와 목적에 맞게 웹 서비스를 묶어 소개한 컬렉션을 WEBTER에서 확인해 보세요.";

/** 컬렉션 목록. 특정 컬렉션·서비스의 제목이 아니라 목록 자체의 제목·설명·대표 주소를 낸다 */
export const metadata: Metadata = {
  title: seoTitle(TITLE),
  description: DESCRIPTION,
  robots: robotsMeta(true),
  ...shareMetadata({
    title: TITLE,
    description: DESCRIPTION,
    path: "/collections",
  }),
};

export default function CollectionsPage() {
  return <CollectionsScreen />;
}
