"use client";

import { useEffect, useState } from "react";
import type { Campaign, CampaignMetrics } from "@/api/campaignTypes";
import { campaignApi } from "@/api/real/campaignApi";
import { boxClass } from "@/components/ui/box";
import { campaignFigureText } from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";

interface Row {
  campaign: Campaign;
  metrics: CampaignMetrics | null;
  failed?: boolean;
}

/**
 * 리포트의 홍보 캠페인 성과(개별 분석 전용). 고른 서비스의 캠페인마다 고른 기간의 유입·이용하기 클릭·반응을 보여 준다.
 * 선택 동의한 방문만 집계하므로 전체 수치와 모집단이 다르다. 수집하지 않은 기간은 0이 아니라 "미수집"으로 보인다.
 */
export function ReportCampaigns({
  serviceId,
  from,
  to,
}: {
  serviceId: number;
  from: string;
  to: string;
}) {
  const key = `${serviceId}:${from}:${to}`;
  const [loaded, setLoaded] = useState<{
    key: string;
    rows?: Row[];
    failed?: boolean;
  } | null>(null);
  useEffect(() => {
    let off = false;
    campaignApi
      .list("SERVICE", String(serviceId))
      .then((list) =>
        Promise.all(
          list.map(async (campaign) => ({
            campaign,
            ...(await campaignApi
              .metrics(campaign.id, from, to)
              .then((metrics) => ({ metrics, failed: false }))
              .catch(() => ({ metrics: null, failed: true }))),
          })),
        ),
      )
      .then((rows) => {
        if (!off) setLoaded({ key, rows });
      })
      .catch(() => {
        if (!off) setLoaded({ key, failed: true });
      });
    return () => {
      off = true;
    };
    // 서비스·기간이 바뀔 때만 다시 받는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  const current = loaded?.key === key ? loaded : null;
  return (
    <section aria-label="홍보 캠페인" className="grid gap-3">
      <h2 className="m-0 text-18 font-bold">홍보 캠페인</h2>
      {!current ? (
        <p className="m-0 py-4 text-muted">불러오는 중…</p>
      ) : current.failed ? (
        <p className="m-0 py-4 text-muted" role="alert">
          캠페인 성과를 불러오지 못했어요.
        </p>
      ) : !current.rows?.length ? (
        <p className="m-0 py-4 text-muted">-</p>
      ) : (
        <div className={cx(boxClass, "overflow-x-auto shadow-card")}>
          <table className="w-full min-w-[420px] border-collapse text-14">
            <thead>
              <tr className="text-left text-12 text-muted">
                <th className="px-4 py-2.5 font-semibold">캠페인</th>
                <th className="px-4 py-2.5 text-right font-semibold">유입</th>
                <th className="px-4 py-2.5 text-right font-semibold">
                  이용하기
                </th>
                <th className="px-4 py-2.5 text-right font-semibold">반응</th>
              </tr>
            </thead>
            <tbody>
              {current.rows.map(({ campaign, metrics, failed }) => (
                <tr key={campaign.id} className="border-t border-border">
                  <td className="px-4 py-3 font-semibold">
                    {campaign.name}
                    {failed && (
                      <span
                        className="ml-2 text-12 font-normal text-wine"
                        role="alert"
                      >
                        지표를 불러오지 못했어요
                      </span>
                    )}
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums">
                    {failed
                      ? "-"
                      : campaignFigureText(metrics?.total.inflowEvents)}
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums">
                    {failed ? "-" : campaignFigureText(metrics?.total.launches)}
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums">
                    {failed
                      ? "-"
                      : campaignFigureText(metrics?.total.reactions)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="m-0 text-12 text-text-3">
        선택 동의한 방문만 집계해서 위 수치와 다를 수 있어요.
      </p>
    </section>
  );
}
