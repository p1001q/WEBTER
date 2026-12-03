import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { firstParam } from "@/lib/query";
import { searchTagParam } from "@/domain/discovery";
import { SearchScreen } from "./_components/SearchScreen";

export const metadata: Metadata = noindexMetadata("검색");

export default async function SearchPage({
  searchParams,
}: {
  searchParams: Promise<{ q?: string | string[]; tag?: string | string[] }>;
}) {
  const sp = await searchParams;
  const q = firstParam(sp.q) ?? "";
  const tag = searchTagParam(firstParam(sp.tag));
  return <SearchScreen key={`${q}\u0000${tag ?? ""}`} q={q} tag={tag} />;
}
