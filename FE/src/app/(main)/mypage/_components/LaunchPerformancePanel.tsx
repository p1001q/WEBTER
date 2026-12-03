"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/api/errors";
import { creatorAnalyticsApi } from "@/api/real/creatorAnalyticsApi";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import {
  LAUNCH_NOTICES,
  LAUNCH_STATE_TEXT,
  LAUNCH_WINDOWS,
  figureText,
  fmtCount,
  pctText,
  type LaunchPerformance,
  type LaunchRow,
} from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";

const card = "rounded-lg border border-border bg-card p-4";

const stamp = (iso: string) =>
  new Date(iso).toLocaleString("ko-KR", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  }) + " (KST)";

const errorText = (e: unknown): string =>
  e instanceof ApiError && e.kind === "auth"
    ? "로그인이 만료됐어요. 다시 로그인해 주세요."
    : "출시 성과를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.";

/** 소통터 수요조사와 출시 이후 성과 비교. 출시 전 값은 알림 발송 시점에 보존한 집계만 보여 준다. */
export function LaunchPerformancePanel() {
  const [days, setDays] = useState<number>(30);
  const [data, setData] = useState<LaunchPerformance | null>(null);
  const [loadedDays, setLoadedDays] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const ctl = new AbortController();
    creatorAnalyticsApi
      .launchPerformance(days, ctl.signal)
      .then((d) => {
        setData(d);
        setError(null);
        setLoadedDays(days);
      })
      .catch((e) => {
        if (ctl.signal.aborted) return;
        setData(null);
        setError(errorText(e));
        setLoadedDays(days);
      });
    return () => ctl.abort();
  }, [days]);

  const loading = loadedDays !== days;
  return (
    <div className="flex flex-col gap-4">
      <section
        className={cx(card, "flex flex-col gap-2")}
        aria-label="출시 성과 안내"
      >
        <SegmentedControl<string>
          label="출시 후 집계 기간"
          value={String(days)}
          onChange={(v) => setDays(Number(v))}
          options={LAUNCH_WINDOWS.map(
            (d) => [String(d), `발송 후 ${d}일`] as const,
          )}
        />
        <ul className="m-0 list-disc pl-5 text-12 text-muted">
          {LAUNCH_NOTICES.map((n) => (
            <li key={n}>{n}</li>
          ))}
        </ul>
      </section>
      {error && (
        <Note role="alert" tone="wine">
          {error}
        </Note>
      )}
      {loading && !data && (
        <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>
      )}
      {data && data.launches.length === 0 && (
        <EmptyState
          title="출시 알림을 보낸 글이 없어요"
          desc="소통터 개발자 게시판에서 출시 알림을 보내면 출시 전후 성과를 비교할 수 있어요."
        />
      )}
      {data?.launches.map((l) => (
        <LaunchCard
          key={l.postId}
          row={l}
          days={data.windowDays}
          busy={loading}
        />
      ))}
    </div>
  );
}

function LaunchCard({
  row,
  days,
  busy,
}: {
  row: LaunchRow;
  days: number;
  busy: boolean;
}) {
  const b = row.before;
  const a = row.after;
  return (
    <section
      className={cx(card, "flex flex-col gap-3", busy && "opacity-60")}
      aria-label={`${row.postTitle} 출시 성과`}
    >
      <div>
        <h3 className="m-0 text-16 font-bold">{row.postTitle}</h3>
        <p className="m-0 mt-1 text-13 text-muted">
          연결 서비스 {row.serviceName ?? "삭제됨"} · 알림 발송 기록{" "}
          {stamp(row.sentAt)} (외부 서비스의 실제 배포 시각이 아니에요) · 발송
          당시 알림 수신 {fmtCount(b.notifiedRecipients)}명
        </p>
      </div>
      <div className="grid gap-4 md:grid-cols-2">
        <div>
          <h4 className="m-0 mb-2 text-14 font-semibold">
            출시 전 (알림 발송 시점에 보존한 집계)
          </h4>
          {b.state === "NOT_RECORDED" ? (
            <p className="m-0 text-13 text-muted">
              미기록 · 복원 불가 — 집계 보존 이전에 보낸 알림이라 당시 투표·신청
              수를 알 수 없어요. 지금 집계로 대신 보여 주지 않아요.
            </p>
          ) : (
            <dl className="m-0 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-13">
              <dt className="text-muted">투표 참여자</dt>
              <dd className="m-0 tabular-nums">{fmtCount(b.voters ?? 0)}명</dd>
              <dt className="text-muted">이용 의향 있음</dt>
              <dd className="m-0 tabular-nums">
                {fmtCount(b.yes ?? 0)}명 ({pctText(b.yesRate)})
              </dd>
              <dt className="text-muted">조건부</dt>
              <dd className="m-0 tabular-nums">
                {fmtCount(b.conditional ?? 0)}명 ({pctText(b.conditionalRate)})
              </dd>
              <dt className="text-muted">이용 의향 없음</dt>
              <dd className="m-0 tabular-nums">
                {fmtCount(b.no ?? 0)}명 ({pctText(b.noRate)})
              </dd>
              <dt className="text-muted">출시 알림 신청</dt>
              <dd className="m-0 tabular-nums">
                {fmtCount(b.subscribers ?? 0)}명
              </dd>
              <dt className="text-muted">공개 의견</dt>
              <dd className="m-0 tabular-nums">
                {fmtCount(b.opinions ?? 0)}개
              </dd>
            </dl>
          )}
        </div>
        <div>
          <h4 className="m-0 mb-2 text-14 font-semibold">
            출시 후 ({row.afterPeriod.from} ~ {row.afterPeriod.to}, 발송 다음
            날부터 {days}일)
          </h4>
          {a === null ? (
            <p className="m-0 text-13 text-muted">
              {LAUNCH_STATE_TEXT[row.state] ?? "값이 없어요."}
            </p>
          ) : (
            <>
              <dl className="m-0 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-13">
                <dt className="text-muted">상세 조회(공식)</dt>
                <dd className="m-0 tabular-nums">
                  {fmtCount(a.metrics.official.views)}
                </dd>
                <dt className="text-muted">이용하기 클릭 수(공식)</dt>
                <dd className="m-0 tabular-nums">
                  {fmtCount(a.metrics.official.launches)}
                </dd>
                <dt className="text-muted">순방문자(동의 기반)</dt>
                <dd className="m-0 tabular-nums">
                  {figureText(a.metrics.detail.detailVisitors)}
                </dd>
                <dt className="text-muted">신규 저장</dt>
                <dd className="m-0 tabular-nums">
                  {fmtCount(a.reactions.save.added)}
                </dd>
                <dt className="text-muted">신규 리뷰</dt>
                <dd className="m-0 tabular-nums">
                  {fmtCount(a.reactions.review.added)}
                </dd>
              </dl>
              {!row.afterComplete && (
                <p className="m-0 mt-2 text-12 text-muted">
                  아직 {days}일이 지나지 않아 오늘까지의 값이에요.
                </p>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  );
}
