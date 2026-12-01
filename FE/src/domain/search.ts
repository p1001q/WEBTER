import type { Service } from "@/api/types";

export interface KeywordHit {
  s: Service;
  score: number;
}
export function keywordSearch(services: Service[], q: string): KeywordHit[] {
  const words = q.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  return services
    .map((s) => {
      const name = s.name.toLowerCase(),
        tl = (s.tagline + " " + s.desc).toLowerCase(),
        tg = s.tags.join(" ").toLowerCase();
      let score = 0;
      words.forEach((w) => {
        if (name.includes(w)) score += 3;
        if (tg.includes(w)) score += 2;
        if (tl.includes(w)) score += 1;
      });
      return { s, score };
    })
    .filter((x) => x.score > 0);
}
