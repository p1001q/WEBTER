"use client";

import { useEffect, useState } from "react";
import {
  creatorAnalyticsApi,
  type DashboardQuery,
} from "@/api/real/creatorReportApi";
import {
  EVENT_LIMIT,
  eventFormError,
  type AnalyticsEventList,
  type EventInput,
} from "@/domain/reportEvents";
import {
  aroundRanges,
  aroundReason,
  compareRows,
  kstToday,
  shiftDate,
  type CompareRow,
} from "@/domain/creatorReport";
import { errorText, type ReportScope } from "./useReport";

export interface EventComparison {
  rows: CompareRow[];
  before: { from: string; to: string };
  after: { from: string; to: string };
}

/**
 * 이벤트 분석의 상태와 서버 연결.
 * - 개별 분석: 서비스의 이벤트 목록(자동·직접 기록)에서 하나를 고르면 서버의 이벤트 전후 비교를 받는다.
 * - 전체 분석: 날짜 하나를 고르면 그 날짜 전후 7일을 내 모든 서비스 합산으로 두 기간 비교한다.
 * 선택한 기준(키)이 바뀔 때만 요청하고, 의존 목록에는 문자열·숫자만 넣는다.
 */
export function useReportEvents(
  scope: ReportScope,
  serviceId: number | null,
  /** 전체 분석에서 등록 이전 구간을 판단할 가장 이른 등록일 */
  registered: string | null,
) {
  const each = scope === "each";
  const [list, setList] = useState<AnalyticsEventList | null>(null);
  const [listKey, setListKey] = useState("");
  const [listError, setListError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);
  const [eventKey, setEventKey] = useState("");
  const [date, setDate] = useState("");
  const [result, setResult] = useState<EventComparison | null>(null);
  const [reason, setReason] = useState<string | null>(null);
  const [resultKey, setResultKey] = useState("");
  const [compareError, setCompareError] = useState<string | null>(null);

  const wantList = `${serviceId}:${reload}`;
  useEffect(() => {
    if (!each || serviceId === null) return;
    const ctl = new AbortController();
    creatorAnalyticsApi
      .events(serviceId, ctl.signal)
      .then((d) => {
        if (ctl.signal.aborted) return;
        setList(d);
        setListError(null);
        setListKey(wantList);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setListError(errorText(e));
        setListKey(wantList);
      });
    return () => ctl.abort();
  }, [each, serviceId, wantList]);

  const sameService = !!list && list.serviceId === serviceId;
  const items = each && sameService ? list.items : [];
  const eventDate = items.find((e) => e.key === eventKey)?.date ?? "";

  // 전체 분석은 날짜가 곧 기준이다. 개별 분석은 고른 이벤트가 기준이다.
  const want = each
    ? eventKey && sameService && eventDate
      ? `e:${serviceId}:${eventKey}`
      : ""
    : date
      ? `d:${date}:${registered}`
      : "";

  useEffect(() => {
    if (!want) return;
    const ctl = new AbortController();
    const done = (
      r: EventComparison | null,
      why: string | null,
      err: string | null,
    ) => {
      if (ctl.signal.aborted) return;
      setResult(r);
      setReason(why);
      setCompareError(err);
      setResultKey(want);
    };
    if (each) {
      if (serviceId === null) return;
      creatorAnalyticsApi
        .compareEvent(serviceId, eventKey, ctl.signal)
        .then((r) => {
          const d = r.comparison?.dashboard;
          if (!r.context.comparable || !d)
            return done(null, r.context.reason ?? "UNKNOWN", null);
          done(
            {
              rows: compareRows(d.previous, d.current),
              before: r.context.base,
              after: r.context.current,
            },
            null,
            null,
          );
        })
        .catch((e) => {
          if (!ctl.signal.aborted) done(null, null, errorText(e));
        });
    } else {
      const why = aroundReason(date, registered, kstToday());
      if (why) {
        done(null, why, null);
        return;
      }
      const { before, after } = aroundRanges(date);
      const q: DashboardQuery = {
        from: after.from,
        to: after.to,
        baseFrom: before.from,
        baseTo: before.to,
      };
      creatorAnalyticsApi
        .compare(q, ctl.signal)
        .then((r) => {
          const d = r.dashboard;
          done(
            { rows: compareRows(d.previous, d.current), before, after },
            null,
            null,
          );
        })
        .catch((e) => {
          if (!ctl.signal.aborted) done(null, null, errorText(e));
        });
    }
    return () => ctl.abort();
    // want가 기준(이벤트·날짜)을 모두 담는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [want]);

  const clear = () => {
    setEventKey("");
    setResult(null);
    setResultKey("");
  };

  /** 저장 성공이면 null, 실패면 안내 문구 */
  const save = async (v: EventInput): Promise<string | null> => {
    if (serviceId === null) return "서비스를 선택해 주세요.";
    const invalid = eventFormError(v, kstToday());
    if (invalid) return invalid;
    try {
      await creatorAnalyticsApi.createEvent(serviceId, v);
      setReload((n) => n + 1);
      return null;
    } catch (e) {
      return errorText(e);
    }
  };
  const remove = async (id: number): Promise<boolean> => {
    if (serviceId === null) return false;
    try {
      await creatorAnalyticsApi.deleteEvent(serviceId, id);
      if (eventKey === `c-${id}`) clear();
      setReload((n) => n + 1);
      return true;
    } catch (e) {
      setListError(errorText(e));
      return false;
    }
  };

  // 전체 분석에서 기준일로 고를 수 있는 가장 늦은 날짜(이후 7일이 모두 지난 날)
  const lastDate = shiftDate(kstToday(), -8);
  const settled = !!want && resultKey === want;
  return {
    items,
    listLoading: each && !sameService && listKey !== wantList,
    listError,
    registeredDate: sameService ? list.registeredDate : null,
    full: sameService && list.customCount >= EVENT_LIMIT,
    eventKey,
    setEventKey,
    date,
    setDate,
    lastDate,
    comparing: !!want && !settled,
    result: settled ? result : null,
    reason: settled ? reason : null,
    compareError: settled ? compareError : null,
    save,
    remove,
  };
}
