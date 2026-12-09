"use client";

import { useEffect, useMemo, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { fetchPopularTags, fetchSimilar } from "@/api/real/discoveryApi";
import type { CategoryId, Service } from "@/api/types";
import { rankTags, similarServices, type TagCount } from "@/domain/discovery";
import { liveServices } from "@/lib/liveServices";
import { useWt } from "@/providers/context";

/**
 * 카테고리(비면 전체)의 태그 상위 목록. 서버가 있으면 서버 집계를, 없으면(목업) 같은 규칙으로 화면에서 센다.
 * `ready` 가 false 이면 아직 받는 중이거나 받지 못한 것이다(받지 못하면 태그 없이 둔다).
 */
export function usePopularTags(
  cats: readonly CategoryId[],
  minServices: number,
  limit: number,
): { tags: TagCount[]; ready: boolean } {
  const wt = useWt();
  const key = `${cats.join(",")}|${minServices}|${limit}`;
  const [loaded, setLoaded] = useState<{
    key: string;
    tags: TagCount[];
  } | null>(null);
  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    fetchPopularTags(cats, minServices, limit, ctl.signal).then(
      (tags) => !ctl.signal.aborted && setLoaded({ key, tags }),
      () => !ctl.signal.aborted && setLoaded({ key, tags: [] }),
    );
    return () => ctl.abort();
    // 조건이 같으면(key) 다시 받지 않는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  const local = useMemo(
    () =>
      realAuth ? [] : rankTags(wt.publicServices, cats, { minServices, limit }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [wt.publicServices, key],
  );
  if (!realAuth) return { tags: local, ready: true };
  const cur = loaded?.key === key ? loaded : null;
  return { tags: cur?.tags ?? [], ready: !!cur };
}

/** 한 서비스의 유사 서비스(화면에는 3개). 서버가 있으면 서버가 고르고, 없으면(목업) 같은 규칙으로 화면에서 고른다 */
export function useSimilarServices(service: Service | undefined): Service[] {
  const wt = useWt();
  const id = service?.id;
  const [loaded, setLoaded] = useState<{ id: string; items: Service[] } | null>(
    null,
  );
  const { adoptServices } = wt;
  useEffect(() => {
    if (!realAuth || !id) return;
    const ctl = new AbortController();
    fetchSimilar(id, ctl.signal).then(
      (r) => {
        if (ctl.signal.aborted) return;
        adoptServices(r.services, r.makers);
        setLoaded({ id, items: r.services });
      },
      () => !ctl.signal.aborted && setLoaded({ id, items: [] }),
    );
    return () => ctl.abort();
    // adoptServices 는 렌더마다 새로 만들어지므로 서비스가 바뀔 때만 받는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);
  const local = useMemo(
    () =>
      !realAuth && service ? similarServices(service, wt.publicServices) : [],
    [service, wt.publicServices],
  );
  const svc = wt.svc;
  const live = useMemo(
    () => (loaded && loaded.id === id ? liveServices(loaded.items, svc) : []),
    [loaded, id, svc],
  );
  // 상세 하단에는 비슷한 서비스를 3개까지만 보여 준다
  if (!realAuth) return local.slice(0, 3);
  return live.slice(0, 3);
}
