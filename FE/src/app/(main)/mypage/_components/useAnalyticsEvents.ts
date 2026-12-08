"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/api/errors";
import {
  creatorAnalyticsApi,
  downloadReport,
  type EventCompareResult,
} from "@/api/real/creatorAnalyticsApi";
import {
  eventFormError,
  type AnalyticsEventList,
  type EventInput,
} from "@/domain/analyticsEvents";
import {
  kstToday,
  presetRange,
  type Dashboard,
} from "@/domain/creatorAnalytics";

export type CompareMode = "around" | "pair";
export const CHART_DAYS = [30, 90, 180] as const;
export type ChartDays = (typeof CHART_DAYS)[number];

const errorText = (e: unknown, fallback: string): string => {
  if (e instanceof ApiError) {
    if (e.kind === "forbidden")
      return "팀 소유 서비스의 상세 분석은 현재 제공하지 않아요.";
    if (e.kind === "notFound")
      return "대상을 찾을 수 없어요. 이미 삭제되었을 수 있어요.";
    if (e.kind === "auth") return "로그인이 만료됐어요. 다시 로그인해 주세요.";
    return e.message;
  }
  return fallback;
};

/**
 * 분석 이벤트 화면의 상태와 서버 연결. 서비스가 바뀌면 이벤트 목록·차트를 새로 받고(이전 요청은 취소),
 * 비교는 "비교하기"를 누른 조건(적용 키)이 바뀔 때만 요청한다. 효과의 의존 목록에는 숫자·문자열만 넣어
 * 렌더마다 새로 만들어지는 함수가 요청을 반복시키지 않는다.
 */
export function useAnalyticsEvents(serviceId: number | null) {
  const [list, setList] = useState<AnalyticsEventList | null>(null);
  const [listKey, setListKey] = useState("");
  const [listError, setListError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);
  const [chartDays, setChartDays] = useState<ChartDays>(90);
  const [chart, setChart] = useState<Dashboard | null>(null);
  const [chartKey, setChartKey] = useState("");
  const [chartError, setChartError] = useState<string | null>(null);
  const [mode, setMode] = useState<CompareMode>("around");
  const [eventKey, setEventKey] = useState("");
  const [otherKey, setOtherKey] = useState("");
  const [applied, setApplied] = useState("");
  const [runs, setRuns] = useState(0);
  const [result, setResult] = useState<EventCompareResult | null>(null);
  const [resultKey, setResultKey] = useState("");
  const [compareError, setCompareError] = useState<string | null>(null);
  const [exporting, setExporting] = useState<"pdf" | "csv" | null>(null);
  const [exportError, setExportError] = useState<string | null>(null);

  const wantList = `${serviceId}:${reload}`;
  useEffect(() => {
    if (serviceId === null) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .events(serviceId, ctl.signal)
      .then((d) => {
        setList(d);
        setListError(null);
        setListKey(wantList);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setListError(errorText(e, "이벤트를 불러오지 못했어요."));
        setListKey(wantList);
      });
    return () => ctl.abort();
  }, [serviceId, wantList]);

  const wantChart = `${serviceId}:${chartDays}`;
  useEffect(() => {
    if (serviceId === null) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .dashboard(
        {
          scope: "services",
          serviceIds: [serviceId],
          ...presetRange(chartDays),
        },
        ctl.signal,
      )
      .then((d) => {
        setChart(d);
        setChartError(null);
        setChartKey(wantChart);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setChart(null);
        setChartError(errorText(e, "성과 그래프를 불러오지 못했어요."));
        setChartKey(wantChart);
      });
    return () => ctl.abort();
  }, [serviceId, chartDays, wantChart]);

  const wantResult = applied ? `${serviceId}:${applied}:${runs}` : "";
  useEffect(() => {
    if (serviceId === null || !applied) return;
    const [ev, other] = applied.split("|");
    const ctl = new AbortController();
    creatorAnalyticsApi
      .compareEvents(serviceId, ev, other || null, ctl.signal)
      .then((r) => {
        setResult(r);
        setCompareError(null);
        setResultKey(wantResult);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setResult(null);
        setCompareError(errorText(e, "비교 결과를 불러오지 못했어요."));
        setResultKey(wantResult);
      });
    return () => ctl.abort();
  }, [serviceId, applied, runs, wantResult]);

  const sameService = !!list && list.serviceId === serviceId;
  const items = sameService ? list.items : [];
  const comparing = !!applied && resultKey !== wantResult;

  const compareFormError = !eventKey
    ? "비교할 이벤트를 선택해 주세요."
    : mode === "pair" && !otherKey
      ? "비교할 두 번째 이벤트를 선택해 주세요."
      : mode === "pair" && eventKey === otherKey
        ? "서로 다른 이벤트를 선택해 주세요."
        : mode === "pair" &&
            items.find((e) => e.key === eventKey)?.date ===
              items.find((e) => e.key === otherKey)?.date
          ? "날짜가 다른 두 이벤트를 선택해 주세요."
          : null;

  const runCompare = () => {
    if (compareFormError) return;
    const key = mode === "pair" ? `${eventKey}|${otherKey}` : `${eventKey}|`;
    setApplied(key);
    setRuns((n) => n + 1);
  };
  const clearCompare = () => {
    setApplied("");
    setResult(null);
    setResultKey("");
    setCompareError(null);
  };

  /** 저장 성공이면 null, 실패면 안내 문구 */
  const save = async (
    v: EventInput,
    editingId: number | null,
  ): Promise<string | null> => {
    if (serviceId === null) return "서비스를 선택해 주세요.";
    const invalid = eventFormError(v, kstToday());
    if (invalid) return invalid;
    try {
      if (editingId === null)
        await creatorAnalyticsApi.createEvent(serviceId, v);
      else await creatorAnalyticsApi.updateEvent(serviceId, editingId, v);
      clearCompare();
      setReload((n) => n + 1);
      return null;
    } catch (e) {
      return errorText(
        e,
        "이벤트를 저장하지 못했어요. 잠시 뒤에 다시 시도해 주세요.",
      );
    }
  };
  const remove = async (id: number): Promise<boolean> => {
    if (serviceId === null) return false;
    try {
      await creatorAnalyticsApi.deleteEvent(serviceId, id);
      clearCompare();
      setReload((n) => n + 1);
      return true;
    } catch (e) {
      setListError(errorText(e, "이벤트를 삭제하지 못했어요."));
      return false;
    }
  };

  const exportAs = async (format: "pdf" | "csv") => {
    const ctx = result?.context;
    if (serviceId === null || !ctx || !result?.comparison) return;
    setExporting(format);
    setExportError(null);
    try {
      await downloadReport(format, {
        scope: "services",
        serviceIds: [serviceId],
        from: ctx.current.from,
        to: ctx.current.to,
        baseFrom: ctx.base.from,
        baseTo: ctx.base.to,
        eventKey: ctx.event.key,
        otherEventKey: ctx.other?.key,
      });
    } catch (e) {
      setExportError(errorText(e, "리포트를 만들지 못했어요."));
    } finally {
      setExporting(null);
    }
  };

  return {
    list: sameService ? list : null,
    listLoading: listKey !== wantList && !sameService,
    listError,
    items,
    chartDays,
    setChartDays,
    chart: chartKey === wantChart ? chart : null,
    chartLoading: chartKey !== wantChart,
    chartError,
    mode,
    setMode,
    eventKey,
    setEventKey,
    otherKey,
    setOtherKey,
    compareFormError,
    runCompare,
    clearCompare,
    result: applied && !comparing ? result : null,
    comparing,
    compareError: applied && !comparing ? compareError : null,
    exporting,
    exportError,
    exportAs,
    save,
    remove,
  };
}
