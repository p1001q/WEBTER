import type { Metadata } from "next";
import { categoryParam } from "@/lib/query";

import { RankedListScreen } from "../_components/RankedListScreen";
import { RankedJsonLd, rankedMetadata } from "../_components/RankedSeo";

type Search = Promise<{ cat?: string | string[] }>;

export async function generateMetadata({
  searchParams,
}: {
  searchParams: Search;
}): Promise<Metadata> {
  return rankedMetadata("trending", (await searchParams).cat);
}

export default async function Page({ searchParams }: { searchParams: Search }) {
  const sp = await searchParams;
  const cat = categoryParam(sp.cat);
  return (
    <>
      <RankedJsonLd kind="trending" cat={cat} />
      <RankedListScreen key={cat} kind="trending" cat={cat} />
    </>
  );
}
