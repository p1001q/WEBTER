"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { ApiError } from "@/api/errors";
import {
  creatorAnalyticsApi,
  downloadReport,
} from "@/api/real/creatorReportApi";
import {
  DEFAULT_DAYS,
  presetRange,
  type Dashboard,
  type Days,
  type Targets,
} from "@/domain/creatorReport";

export type ReportScope = "each" | "all";

export const errorText = (e: unknown): string => {
  if (e instanceof ApiError) {
    // 분석 이용권 등 지갑 쪽 안내는 서버 문구를 그대로 보여 준다
    if (e.kind === "forbidden")
      return e.code?.startsWith("WALLET_")
        ? e.message
        : "팀 소유 서비스의 리포트는 아직 제공하지 않아요.";
    if (e.kind === "notFound") return "대상을 찾을 수 없어요.";
    if (e.kind === "auth") return "로그인이 만료됐어요. 다시 로그인해 주세요.";
    return e.message;
  }
  return "리포트를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.";
};

/**
 * 리포트의 상태와 조회. 대상 서비스 목록은 한 번만 받고, 대시보드는 (대상·기간)이 바뀔 때만 다시 받는다(이전 요청은 취소).
 * 효과의 의존 목록에는 숫자·문자열 키만 넣어 렌더마다 새로 만들어지는 값이 요청을 반복시키지 않는다.
 */
export function useReport() {
  const [targets, setTargets] = useState<Targets | null>(null);
  const [targetError, setTargetError] = useState<string | null>(null);
  const [scope, setScope] = useState<ReportScope>("each");
  const [picked, setPicked] = useState<number | null>(null);
  const [days, setDays] = useState<Days>(DEFAULT_DAYS);
  const [data, setData] = useState<Dashboard | null>(null);
  const [loadedKey, setLoadedKey] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState<string | null>(null);

  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .targets(ctl.signal)
      .then((d) => {
        if (!ctl.signal.aborted) setTargets(d);
      })
      .catch((e) => {
        if (!ctl.signal.aborted) setTargetError(errorText(e));
      });
    return () => ctl.abort();
  }, []);

  const services = targets?.services ?? [];
  const serviceId =
    picked !== null && services.some((s) => s.id === picked)
      ? picked
      : (services[0]?.id ?? null);
  // 개별 분석은 고른 서비스 하나, 전체 분석은 비워서 개인 서비스 전체를 합친다
  const ids = scope === "each" ? serviceId : 0;
  const key = `${scope}:${ids}:${days}`;
  const ready = services.length > 0 && ids !== null;

  useEffect(() => {
    if (!realAuth || !ready) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .dashboard(
        {
          serviceIds: scope === "each" && ids ? [ids] : undefined,
          ...presetRange(days),
        },
        ctl.signal,
      )
      .then((d) => {
        if (ctl.signal.aborted) return;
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
    // key가 scope·ids·days를 모두 담는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, ready]);

  const download = async () => {
    if (!data || loadedKey !== key) return;
    setExporting(true);
    setExportError(null);
    try {
      await downloadReport({
        serviceIds: scope === "each" && ids ? [ids] : undefined,
        from: data.period.from,
        to: data.period.to,
      });
    } catch (e) {
      setExportError(errorText(e));
    } finally {
      setExporting(false);
    }
  };

  return {
    targets,
    targetError,
    services,
    scope,
    setScope,
    serviceId,
    setServiceId: setPicked,
    days,
    setDays,
    data,
    error,
    loading: ready && loadedKey !== key,
    ready,
    exporting,
    exportError,
    download,
  };
}
