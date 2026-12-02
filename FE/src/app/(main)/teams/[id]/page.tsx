import type { Metadata } from "next";
import { TeamProfileScreen } from "../_components/TeamProfileScreen";

export const metadata: Metadata = { title: "팀" };

export default async function TeamPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <TeamProfileScreen key={id} id={id} />;
}
