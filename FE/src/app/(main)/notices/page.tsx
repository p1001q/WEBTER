import type { Metadata } from "next";
import { NoticeListScreen } from "./_components/NoticeListScreen";

export const metadata: Metadata = { title: "공지사항" };

export default function NoticesPage() {
  return <NoticeListScreen />;
}
