"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/api/errors";
import type { Campaign, CampaignMetrics } from "@/api/campaignTypes";
import { campaignApi } from "@/api/real/campaignApi";
import { Note } from "@/components/ui/Note";
import {
  campaignFigureText,
  campaignRateText,
  rateBasis,
  type Dashboard,
} from "@/domain/creatorAnalytics";

const card = "rounded-lg border border-border bg-card p-4";

const SOURCE_NOTE: Record<CampaignMetrics["source"], string> = {
  RAW: "선택 동의한 세션의 상세 분석 원본에서 계산했어요.",
  ROLLUP:
    "원본 보관 기간이 지나 일별 가산 집계로 보여 줘요. 방문자·세션처럼 중복을 제거하는 값은 계산할 수 없어요.",
  NONE: "이 기간에는 상세 분석을 수집하지 않았어요. 0건이 아니라 미수집이에요.",
};

const ROWS: [
  string,
  "inflowEvents" | "inflowSessions" | "visitors" | "launches" | "reactions",
][] = [
  ["유입(주소 접속 수)", "inflowEvents"],
  ["유입 세션", "inflowSessions"],
  ["순방문자(UV)", "visitors"],
  ["이용하기 클릭", "launches"],
  ["반응(저장·좋아요·아쉬워요·리뷰 신규)", "reactions"],
];

function errorText(e: unknown): string {
  if (e instanceof ApiError && e.kind === "notFound")
    return "캠페인을 찾을 수 없어요.";
  if (e instanceof ApiError && e.kind === "forbidden")
    return "이 캠페인의 성과를 볼 수 없어요.";
  return "캠페인 성과를 불러오지 못했어요. 잠시 뒤에 다시 시도해 주세요.";
}

/**
 * 캠페인 성과(개인 소유 서비스·컬렉션 제작자 전용). 대시보드와 같은 기간·같은 값 정의를 쓰며
 * 전체 공식 성과에는 더하지 않는다. 컬렉션 캠페인은 유입·순방문자만 제공한다.
 */
export function CampaignMetricsPanel({ data }: { data: Dashboard }) {
  const collection = data.scope === "COLLECTION" ? data.collection : null;
  const [serviceId, setServiceId] = useState<number | null>(null);
  const svc =
    data.scope === "SERVICES"
      ? data.targets.some((t) => t.id === serviceId)
        ? serviceId
        : (data.targets[0]?.id ?? null)
      : null;
  const target: { type: "SERVICE" | "COLLECTION"; id: string } | null =
    collection
      ? { type: "COLLECTION", id: String(collection.collectionId) }
      : svc !== null
        ? { type: "SERVICE", id: String(svc) }
        : null;
  const targetKey = target ? `${target.type}:${target.id}` : "";

  const [list, setList] = useState<{ key: string; items: Campaign[] } | null>(
    null,
  );
  const [campaignId, setCampaignId] = useState<number | null>(null);
  const [listError, setListError] = useState<string | null>(null);
  useEffect(() => {
    if (!target) return;
    let off = false;
    campaignApi
      .list(target.type, target.id)
      .then((items) => {
        if (off) return;
        setList({ key: targetKey, items });
        setListError(null);
      })
      .catch((e) => {
        if (off) return;
        setList({ key: targetKey, items: [] });
        setListError(errorText(e));
      });
    return () => {
      off = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [targetKey]);
  const items = list?.key === targetKey ? list.items : null;
  const selected =
    items?.find((c) => c.id === campaignId) ?? items?.[0] ?? null;

  const { from, to } = data.period;
  const metricsKey = selected ? `${selected.id}:${from}:${to}` : "";
  const [loaded, setLoaded] = useState<{
    key: string;
    metrics?: CampaignMetrics;
    error?: string;
  } | null>(null);
  useEffect(() => {
    if (!selected) return;
    let off = false;
    campaignApi
      .metrics(selected.id, from, to)
      .then((metrics) => {
        if (!off) setLoaded({ key: metricsKey, metrics });
      })
      .catch((e) => {
        if (!off) setLoaded({ key: metricsKey, error: errorText(e) });
      });
    return () => {
      off = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [metricsKey]);
  const current = loaded?.key === metricsKey ? loaded : null;
  const m = current?.metrics;

  if (!target) return null;
  return (
    <section className={card} aria-label="캠페인 성과">
      <h3 className="m-0 mb-1 text-16 font-bold">캠페인 성과</h3>
      <p className="m-0 mb-3 text-13 text-muted">
        위에서 고른 기간({from} ~ {to}) 기준이에요. 선택 동의한 세션의 상세
        분석만으로 계산하므로 전체 공식 성과와 모집단이 달라요. QR 코드는 QR
        코드 주소로 접속한 수이지 카메라 스캔 수가 아니고, 이용하기 클릭은 외부
        서비스 접속 성공이 아니에요.
      </p>
      <div className="mb-3 flex flex-wrap gap-3 text-13">
        {data.scope === "SERVICES" && data.targets.length > 1 && (
          <label className="flex flex-col gap-1 font-semibold">
            서비스
            <select
              value={svc ?? ""}
              onChange={(e) => {
                setServiceId(Number(e.target.value));
                setCampaignId(null);
              }}
              className="h-ctl-md rounded-md border border-border px-2 font-normal"
            >
              {data.targets.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </label>
        )}
        {items && items.length > 0 && (
          <label className="flex flex-col gap-1 font-semibold">
            캠페인
            <select
              value={selected?.id ?? ""}
              onChange={(e) => setCampaignId(Number(e.target.value))}
              className="h-ctl-md rounded-md border border-border px-2 font-normal"
            >
              {items.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      {listError && (
        <Note role="alert" tone="wine">
          {listError}
        </Note>
      )}
      {!items && !listError && <p className="m-0 text-muted">불러오는 중…</p>}
      {items && items.length === 0 && !listError && (
        <p className="m-0 text-13 text-muted">
          이 대상에는 아직 캠페인이 없어요. 공유 메뉴에서 캠페인을 만들면 성과가
          여기에 표시돼요.
        </p>
      )}
      {selected && !current && <p className="m-0 text-muted">불러오는 중…</p>}
      {current?.error && (
        <Note role="alert" tone="wine">
          {current.error}
        </Note>
      )}
      {m && (
        <>
          <p className="m-0 mb-2 text-13 text-text-2">
            {SOURCE_NOTE[m.source]}
          </p>
          <div className="overflow-x-auto">
            <table className="w-full min-w-[420px] border-collapse text-13">
              <thead>
                <tr className="text-left text-muted">
                  <th className="py-1.5 pr-3 font-semibold">지표</th>
                  <th className="px-3 py-1.5 text-right font-semibold">전체</th>
                  <th className="px-3 py-1.5 text-right font-semibold">링크</th>
                  <th className="px-3 py-1.5 text-right font-semibold">
                    QR 코드
                  </th>
                </tr>
              </thead>
              <tbody>
                {ROWS.map(([label, key]) => (
                  <tr key={key} className="border-t border-border">
                    <th className="py-1.5 pr-3 text-left font-normal">
                      {label}
                    </th>
                    <td className="px-3 py-1.5 text-right font-mono">
                      {campaignFigureText(m.total[key])}
                    </td>
                    <td className="px-3 py-1.5 text-right font-mono">
                      {campaignFigureText(m.paths.link[key])}
                    </td>
                    <td className="px-3 py-1.5 text-right font-mono">
                      {campaignFigureText(m.paths.qr[key])}
                    </td>
                  </tr>
                ))}
                <tr className="border-t border-border">
                  <th className="py-1.5 pr-3 text-left font-normal">
                    전환율(이용하기 ÷ 유입 세션)
                  </th>
                  {[m.total, m.paths.link, m.paths.qr].map((p, i) => (
                    <td key={i} className="px-3 py-1.5 text-right font-mono">
                      {campaignRateText(p.conversion)}
                      {rateBasis(p.conversion) && (
                        <span className="block text-12 text-muted">
                          {rateBasis(p.conversion)}
                        </span>
                      )}
                    </td>
                  ))}
                </tr>
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}
