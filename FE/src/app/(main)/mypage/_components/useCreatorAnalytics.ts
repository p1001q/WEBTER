"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { ApiError } from "@/api/errors";
import {
  creatorAnalyticsApi,
  downloadReport,
  type DashboardQuery,
} from "@/api/real/creatorAnalyticsApi";
import {
  DEFAULT_DAYS,
  presetRange,
  rangeError,
  type Dashboard,
  type Targets,
  type VersionCompare,
} from "@/domain/creatorAnalytics";

export type Scope = "services" | "collection" | "profile";
export type Preset = "7" | "30" | "90" | "custom";
export type View = "overview" | "compare" | "events" | "launch";

export const errorText = (e: unknown): string => {
  if (e instanceof ApiError) {
    if (e.kind === "forbidden")
      return "팀 소유 서비스·컬렉션의 상세 분석은 현재 제공하지 않아요.";
    if (e.kind === "notFound") return "분석할 대상을 찾을 수 없어요.";
    if (e.kind === "auth") return "로그인이 만료됐어요. 다시 로그인해 주세요.";
    return e.message;
  }
  return "분석 정보를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.";
};

/**
 * 성과 분석 패널의 상태와 조회·내보내기. 대상 목록, 대시보드(조건이 바뀌면 이전 요청을 취소), 버전 전후, PDF·CSV를 맡는다.
 * 화면은 이 값을 그리기만 한다.
 */
export function useCreatorAnalytics() {
  const [targets, setTargets] = useState<Targets | null>(null);
  const [targetError, setTargetError] = useState<string | null>(null);
  const [scope, setScope] = useState<Scope>("services");
  const [picked, setPicked] = useState<number[]>([]);
  const [collectionId, setCollectionId] = useState<number | null>(null);
  const [preset, setPreset] = useState<Preset>(String(DEFAULT_DAYS) as Preset);
  const initial = presetRange(DEFAULT_DAYS);
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [applied, setApplied] = useState<DashboardQuery>({
    scope: "services",
    ...initial,
  });
  const [data, setData] = useState<Dashboard | null>(null);
  const [loadedKey, setLoadedKey] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [versionWindow, setVersionWindow] = useState<number>(14);
  const [versionService, setVersionService] = useState<number | null>(null);
  const [versions, setVersions] = useState<VersionCompare[] | null>(null);
  const [versionError, setVersionError] = useState<string | null>(null);
  const [exporting, setExporting] = useState<"pdf" | "csv" | null>(null);
  const [exportError, setExportError] = useState<string | null>(null);
  const [view, setView] = useState<View>("overview");

  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .targets(ctl.signal)
      .then((t) => {
        setTargets(t);
        if (t.services.length === 0 && t.collections.length > 0) {
          setScope("collection");
          setCollectionId(t.collections[0].id);
          setApplied((a) => ({
            ...a,
            scope: "collection",
            collectionId: t.collections[0].id,
          }));
        } else if (t.services.length === 0) {
          // 개인 서비스·컬렉션이 없어도 본인 프로필 방문 분석은 볼 수 있다
          setScope("profile");
          setApplied((a) => ({ ...a, scope: "profile" }));
        }
      })
      .catch((e) => {
        if (!ctl.signal.aborted) setTargetError(errorText(e));
      });
    return () => ctl.abort();
  }, []);

  const key = JSON.stringify(applied);
  // 본인 프로필 분석은 대상 서비스가 없어도 항상 선택할 수 있다
  const hasTargets = !!targets;
  useEffect(() => {
    if (!realAuth || !hasTargets) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .dashboard(applied, ctl.signal)
      .then((d) => {
        setData(d);
        setError(null);
        setLoadedKey(key);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setData(null);
        setError(errorText(e));
        setLoadedKey(key);
      });
    return () => ctl.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, hasTargets]);
  const loading = hasTargets && loadedKey !== key;

  const targetsOfData = data?.targets;
  const vsId =
    versionService && targetsOfData?.some((t) => t.id === versionService)
      ? versionService
      : (targetsOfData?.[0]?.id ?? null);
  const showVersions = data?.scope === "SERVICES" && vsId !== null;
  const versionKey = showVersions ? `${vsId}:${versionWindow}` : "";
  const [versionLoaded, setVersionLoaded] = useState("");
  useEffect(() => {
    if (!showVersions || vsId === null) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .versions(vsId, versionWindow, ctl.signal)
      .then((v) => {
        setVersions(v);
        setVersionError(null);
        setVersionLoaded(versionKey);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setVersions(null);
        setVersionError(errorText(e));
        setVersionLoaded(versionKey);
      });
    return () => ctl.abort();
  }, [showVersions, vsId, versionWindow, versionKey]);

  const fieldError = preset === "custom" ? rangeError(from, to) : null;

  const apply = (
    next: Partial<DashboardQuery> & { range?: { from: string; to: string } },
  ) => {
    const r = next.range ?? { from: applied.from, to: applied.to };
    setApplied({
      scope: next.scope ?? applied.scope,
      serviceIds: "serviceIds" in next ? next.serviceIds : applied.serviceIds,
      collectionId:
        "collectionId" in next ? next.collectionId : applied.collectionId,
      from: r.from,
      to: r.to,
    });
  };
  const pickPreset = (p: Preset) => {
    setPreset(p);
    if (p !== "custom") {
      const r = presetRange(Number(p));
      setFrom(r.from);
      setTo(r.to);
      apply({ range: r });
    }
  };
  const changeScope = (s: Scope) => {
    setScope(s);
    if (s === "collection") {
      const id = collectionId ?? targets?.collections[0]?.id ?? null;
      setCollectionId(id);
      apply({ scope: "collection", collectionId: id ?? undefined });
    } else if (s === "profile") apply({ scope: "profile" });
    else apply({ scope: "services", serviceIds: picked });
  };
  const toggleService = (id: number) => {
    const next = picked.includes(id)
      ? picked.filter((x) => x !== id)
      : [...picked, id];
    setPicked(next);
    apply({ scope: "services", serviceIds: next });
  };

  const exportAs = async (format: "pdf" | "csv") => {
    setExporting(format);
    setExportError(null);
    try {
      await downloadReport(format, applied);
    } catch (e) {
      setExportError(errorText(e));
    } finally {
      setExporting(null);
    }
  };

  return {
    targets,
    targetError,
    scope,
    picked,
    collectionId,
    preset,
    from,
    to,
    setFrom,
    setTo,
    applied,
    data,
    error,
    loading,
    hasTargets,
    versionWindow,
    setVersionWindow,
    versionService,
    setVersionService,
    setCollectionId,
    vsId,
    showVersions,
    versions,
    versionError,
    versionLoaded,
    versionKey,
    exporting,
    exportError,
    view,
    setView,
    fieldError,
    apply,
    pickPreset,
    changeScope,
    toggleService,
    exportAs,
  };
}
