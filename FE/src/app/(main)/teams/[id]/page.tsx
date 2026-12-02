import type { Metadata } from "next";
import { realAuth } from "@/api/auth/config";
import { teamMetadata } from "@/api/real/entityMeta";
import { TeamProfileScreen } from "../_components/TeamProfileScreen";

export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  if (!realAuth) return { title: "팀" };
  const { id } = await params;
  return (await teamMetadata(id)) ?? { title: "팀" };
}

export default async function TeamPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  return <TeamProfileScreen key={id} id={id} />;
}
