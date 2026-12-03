import type { Metadata } from "next";
import { NoticeDetailScreen } from "../_components/NoticeDetailScreen";

export const metadata: Metadata = { title: "공지사항" };

export default async function NoticeDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <NoticeDetailScreen key={id} id={id} />;
}
