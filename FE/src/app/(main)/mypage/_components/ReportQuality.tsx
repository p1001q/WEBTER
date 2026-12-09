"use client";

import { useCallback, useEffect, useState } from "react";
import { toApiError } from "@/api/errors";
import {
  qualityApi,
  type QualityDevice,
  type QualityOverview,
  type QualityReport,
} from "@/api/real/qualityApi";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";

const CATEGORY = [
  ["performance", "성능"],
  ["accessibility", "접근성"],
  ["best-practices", "권장사항"],
  ["seo", "SEO"],
] as const;

const when = (iso: string) =>
  new Date(iso).toLocaleString("ko-KR", {
    year: "numeric",
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });

/** 점수 색: 90 이상 초록, 50 이상 노랑, 그 아래 빨강(Lighthouse 기준). 점수가 없으면 회색 */
const scoreInk = (v: number | null) =>
  v == null
    ? "text-text-3"
    : v >= 90
      ? "text-price-free"
      : v >= 50
        ? "text-gold-deep"
        : "text-wine";

/**
 * 리포트의 배포 URL 품질 진단(개별 분석 전용). 서비스에 등록된 배포 주소를 PageSpeed Insights(Lighthouse)로 측정한 결과를
 * 보여 준다. 측정은 버튼을 눌러야 하고, 24시간 안의 결과는 재사용한다. 실패하거나 측정하지 않은 값은 0점이 아니라 "-"로 둔다.
 */
export function ReportQuality({ serviceId }: { serviceId: number }) {
  const [device, setDevice] = useState<QualityDevice>("MOBILE");
  const [view, setView] = useState<{
    key: string;
    data?: QualityOverview;
    error?: string;
  } | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string>();
  const key = `${serviceId}:${device}`;
  const load = useCallback(() => {
    let off = false;
    qualityApi.overview(serviceId, device).then(
      (data) => {
        if (!off) setView({ key, data });
      },
      (e: unknown) => {
        if (!off) setView({ key, error: toApiError(e).message });
      },
    );
    return () => {
      off = true;
    };
  }, [serviceId, device, key]);
  useEffect(() => load(), [load]);
  const current = view?.key === key ? view : null;
  const data = current?.data;

  const measure = async (force: boolean) => {
    setBusy(true);
    setMessage(undefined);
    try {
      const r = await qualityApi.measure(serviceId, device, force);
      setMessage(
        r.cached
          ? "24시간 안에 측정한 결과를 보여 드려요."
          : "측정을 마쳤어요.",
      );
    } catch (e) {
      setMessage(toApiError(e).message);
    } finally {
      setBusy(false);
      load();
    }
  };

  const shown: QualityReport | null = data?.lastSuccess ?? null;
  const failedAfter =
    data?.latest?.status === "FAILED" &&
    (!shown || data.latest.measuredAt > shown.measuredAt);
  const waiting =
    data?.nextAllowedAt && new Date(data.nextAllowedAt) > new Date();
  const limitReached = data ? data.remainingToday <= 0 : false;

  return (
    <section aria-label="배포 품질 진단" className="grid gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="m-0 text-18 font-bold">배포 품질 진단</h2>
        <SegmentedControl<QualityDevice>
          label="측정 기기"
          value={device}
          onChange={(d) => {
            setMessage(undefined);
            setDevice(d);
          }}
          options={[
            ["MOBILE", "모바일"],
            ["DESKTOP", "데스크톱"],
          ]}
        />
      </div>
      <p className="m-0 text-13 text-muted">
        등록한 서비스 주소를 Google PageSpeed Insights(Lighthouse)로 측정해요.
        24시간 안의 결과는 다시 쓰고, 측정은 버튼을 눌러야 시작돼요.
      </p>
      {!current ? (
        <p className="m-0 py-4 text-muted" aria-busy="true">
          불러오는 중…
        </p>
      ) : current.error ? (
        <div role="alert" className="py-2">
          <p className="mb-2 text-wine">{current.error}</p>
          <Button size="sm" variant="ghost" onClick={load}>
            다시 시도
          </Button>
        </div>
      ) : data ? (
        <>
          {!data.available && (
            <Note>
              품질 진단이 아직 준비되지 않았어요. 서버 설정이 끝나면 쓸 수
              있어요.
            </Note>
          )}
          {message && (
            <Note role="status" tone={busy ? "navy" : undefined}>
              {message}
            </Note>
          )}
          {failedAfter && data.latest && (
            <Note tone="wine" role="alert">
              {when(data.latest.measuredAt)}에 측정하지 못했어요. 점수는
              표시하지 않아요. 잠시 뒤에 다시 시도해 주세요.
            </Note>
          )}
          {shown?.scores && shown.details ? (
            <div className={cx(boxClass, "grid gap-4 p-5 shadow-card")}>
              <div className="grid grid-cols-4 gap-3 @max-[560px]/app:grid-cols-2">
                {CATEGORY.map(([k, label]) => {
                  const v =
                    shown.scores?.[
                      k === "best-practices"
                        ? "bestPractices"
                        : (k as "performance" | "accessibility" | "seo")
                    ] ?? null;
                  return (
                    <div key={k} className="grid gap-0.5">
                      <span className="text-12 text-muted">{label}</span>
                      <b
                        className={cx(
                          "text-28 font-extrabold tabular-nums",
                          scoreInk(v),
                        )}
                      >
                        {v == null ? "-" : v}
                      </b>
                    </div>
                  );
                })}
              </div>
              <dl className="m-0 grid gap-1 text-12 text-text-3">
                <div className="flex flex-wrap gap-x-2">
                  <dt>측정 주소</dt>
                  <dd className="m-0 break-all">{shown.url}</dd>
                </div>
                <div className="flex flex-wrap gap-x-2">
                  <dt>측정 시각</dt>
                  <dd className="m-0">{when(shown.measuredAt)}</dd>
                </div>
                <div className="flex flex-wrap gap-x-2">
                  <dt>측정 조건</dt>
                  <dd className="m-0">
                    {shown.device === "MOBILE" ? "모바일" : "데스크톱"} ·
                    Lighthouse {shown.details.lighthouseVersion}
                  </dd>
                </div>
              </dl>
              {shown.details.metrics.length > 0 && (
                <ul className="m-0 flex list-none flex-wrap gap-x-5 gap-y-1 p-0 text-13">
                  {shown.details.metrics.map((m) => (
                    <li key={m.id}>
                      <span className="text-muted">{m.label}</span>{" "}
                      <b>{m.value || "-"}</b>
                    </li>
                  ))}
                </ul>
              )}
              {shown.details.recommendations.length > 0 ? (
                <div className="grid gap-3">
                  <h3 className="m-0 text-14 font-bold">주요 개선 항목</h3>
                  {CATEGORY.map(([k, label]) => {
                    const items = shown.details!.recommendations.filter(
                      (r) => r.category === k,
                    );
                    return items.length ? (
                      <div key={k}>
                        <div className="mb-1 text-12 font-semibold text-muted">
                          {label}
                        </div>
                        <ul className="m-0 grid list-none gap-1 p-0 text-13">
                          {items.map((r) => (
                            <li key={r.id} className="flex gap-2">
                              <span aria-hidden="true">·</span>
                              <span>
                                {r.title}
                                {r.value && (
                                  <span className="text-text-3">
                                    {" "}
                                    ({r.value})
                                  </span>
                                )}
                              </span>
                            </li>
                          ))}
                        </ul>
                      </div>
                    ) : null;
                  })}
                </div>
              ) : (
                <p className="m-0 text-13 text-muted">
                  개선이 필요한 항목이 없어요.
                </p>
              )}
              <a
                href={shown.details.detailUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="text-13 text-muted underline underline-offset-[3px] hover:text-ink"
              >
                PageSpeed Insights에서 자세히 보기
              </a>
            </div>
          ) : (
            <p className="m-0 py-2 text-muted">
              아직 측정한 결과가 없어요. 점수는 측정한 뒤에 보여요.
            </p>
          )}
          <div className="flex flex-wrap items-center gap-3">
            <Button
              size="sm"
              disabled={
                busy || !data.available || !!waiting || (limitReached && !shown)
              }
              onClick={() => void measure(!!shown)}
            >
              {busy
                ? "측정 중… 최대 1분 걸려요"
                : shown
                  ? "다시 측정"
                  : "측정하기"}
            </Button>
            <span className="text-12 text-text-3">
              {waiting
                ? "방금 측정해서 잠시 뒤에 다시 할 수 있어요."
                : `오늘 ${data.remainingToday}회 더 측정할 수 있어요.`}
            </span>
          </div>
          <p className="m-0 text-12 text-text-3">
            외부 진단 서비스 상태에 따라 실패할 수 있어요. 실패한 측정은 점수로
            표시하지 않아요.
          </p>
        </>
      ) : null}
    </section>
  );
}
