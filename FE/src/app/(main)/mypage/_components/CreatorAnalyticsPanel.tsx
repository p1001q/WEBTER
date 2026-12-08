"use client";

import { realAuth } from "@/api/auth/config";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { PRESETS, kstToday } from "@/domain/creatorAnalytics";
import { cx } from "@/lib/cx";
import { AnalyticsEventsPanel } from "./AnalyticsEventsPanel";
import { CampaignMetricsPanel } from "./CampaignMetricsPanel";
import { LaunchPerformancePanel } from "./LaunchPerformancePanel";
import { PeriodComparePanel } from "./PeriodComparePanel";

import {
  useCreatorAnalytics,
  type Preset,
  type Scope,
  type View,
} from "./useCreatorAnalytics";
import {
  card,
  h3,
  Overview,
  ServicesBody,
  ProfileBody,
  CollectionBody,
  MetricHelp,
} from "./CreatorAnalyticsSections";

/** 마이페이지 성과 분석: 개인 소유 서비스·컬렉션의 성과, 기간 비교, 버전 전후, PDF·CSV */
export function CreatorAnalyticsPanel() {
  const {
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
    setVersionService,
    setCollectionId,
    vsId,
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
  } = useCreatorAnalytics();
  if (!realAuth)
    return (
      <Note>
        성과 분석은 서버와 연결된 환경에서만 볼 수 있어요. 현재는 목업 환경이라
        표시할 실제 집계가 없습니다.
      </Note>
    );
  if (targetError)
    return (
      <Note role="alert" tone="wine">
        {targetError}
      </Note>
    );
  if (!targets)
    return <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>;

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1.5">
        <p className="m-0 text-14 text-text-2">
          내가 개인으로 등록한 서비스와 컬렉션의 성과예요. 현재 모든 분석과 분석
          리포트는 무료로 제공돼요.
        </p>
        {targets.hasTeamAssets && (
          <Note tone="butter">
            팀 소유 서비스·컬렉션의 상세 분석은 현재 제공하지 않아요(보류). 팀의
            공개 기본 통계는 기존 화면에서 계속 볼 수 있어요.
          </Note>
        )}
      </div>

      <SegmentedControl<View>
        label="분석 보기"
        value={view}
        onChange={setView}
        options={[
          ["overview", "기본 성과"],
          ["compare", "기간 비교"],
          ["events", "분석 이벤트"],
          ["launch", "출시 성과"],
        ]}
      />

      {view === "launch" ? (
        <LaunchPerformancePanel />
      ) : view === "events" ? (
        <AnalyticsEventsPanel services={targets.services} />
      ) : !hasTargets ? (
        <EmptyState
          title="분석할 개인 서비스·컬렉션이 없어요"
          desc="서비스를 등록하거나 컬렉션을 만들면 성과를 볼 수 있어요."
          icon="plus"
        />
      ) : (
        <>
          <section
            className={cx(card, "flex flex-col gap-3")}
            aria-label="분석 대상과 기간"
          >
            <div className="flex flex-wrap items-center gap-3">
              <SegmentedControl<Scope>
                label="분석 대상 종류"
                value={scope}
                onChange={changeScope}
                options={[
                  ["services", "서비스"],
                  ["collection", "컬렉션"],
                  ["profile", "내 프로필"],
                ]}
              />
              {view === "overview" && (
                <SegmentedControl<Preset>
                  label="분석 기간"
                  value={preset}
                  onChange={pickPreset}
                  options={[
                    ...PRESETS.map(
                      (d) => [String(d) as Preset, `최근 ${d}일`] as const,
                    ),
                    ["custom", "직접 지정"],
                  ]}
                />
              )}
            </div>
            {view === "overview" && preset === "custom" && (
              <div className="flex flex-wrap items-end gap-2 text-13">
                <label className="flex flex-col gap-1">
                  시작일
                  <input
                    type="date"
                    value={from}
                    max={kstToday()}
                    onChange={(e) => setFrom(e.target.value)}
                    className="h-ctl-sm rounded-md border border-border px-2"
                  />
                </label>
                <label className="flex flex-col gap-1">
                  종료일
                  <input
                    type="date"
                    value={to}
                    max={kstToday()}
                    onChange={(e) => setTo(e.target.value)}
                    className="h-ctl-sm rounded-md border border-border px-2"
                  />
                </label>
                <Button
                  size="sm"
                  disabled={!!fieldError}
                  onClick={() => apply({ range: { from, to } })}
                >
                  적용
                </Button>
                {fieldError && (
                  <span role="alert" className="text-wine">
                    {fieldError}
                  </span>
                )}
              </div>
            )}
            {scope === "profile" ? (
              <p className="m-0 text-13 text-muted">
                내 개인 프로필의 방문(조회) 성과예요. 팀 프로필 분석은 제공하지
                않아요.
              </p>
            ) : scope === "services" ? (
              <fieldset className="m-0 border-0 p-0">
                <legend className="mb-1.5 text-13 font-semibold">
                  서비스 선택{" "}
                  <span className="font-normal text-muted">
                    (선택하지 않으면 개인 서비스 전체)
                  </span>
                </legend>
                {targets.services.length === 0 ? (
                  <span className="text-13 text-muted">
                    개인으로 등록한 서비스가 없어요.
                  </span>
                ) : (
                  <div className="flex flex-wrap gap-2">
                    {targets.services.map((s) => (
                      <label
                        key={s.id}
                        className={cx(
                          "inline-flex cursor-pointer items-center gap-1.5 rounded-pill border px-3 py-1 text-13",
                          picked.includes(s.id)
                            ? "border-navy bg-navy-50"
                            : "border-border",
                        )}
                      >
                        <input
                          type="checkbox"
                          checked={picked.includes(s.id)}
                          onChange={() => toggleService(s.id)}
                        />
                        {s.name}
                        {s.visibility !== "PUBLIC" && (
                          <span className="text-muted">(비공개 상태)</span>
                        )}
                      </label>
                    ))}
                  </div>
                )}
              </fieldset>
            ) : (
              <label className="flex flex-col gap-1 text-13 font-semibold">
                컬렉션
                <select
                  value={collectionId ?? ""}
                  onChange={(e) => {
                    const id = Number(e.target.value);
                    setCollectionId(id);
                    apply({ scope: "collection", collectionId: id });
                  }}
                  className="h-ctl-md max-w-sm rounded-md border border-border px-2 font-normal"
                >
                  {targets.collections.length === 0 && (
                    <option value="">개인 컬렉션이 없어요</option>
                  )}
                  {targets.collections.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.title}
                      {c.othersServiceCount > 0
                        ? ` (타인 서비스 ${c.othersServiceCount}개 포함)`
                        : ""}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </section>

          {view === "compare" && <PeriodComparePanel target={applied} />}
          {view === "overview" && error && (
            <Note role="alert" tone="wine">
              {error}
            </Note>
          )}
          {view === "overview" && loading && !data && (
            <p className="m-0 py-10 text-center text-muted">불러오는 중…</p>
          )}
          {view === "overview" && data && (
            <div
              className={cx("flex flex-col gap-4", loading && "opacity-60")}
              aria-busy={loading}
            >
              <Overview data={data} />
              {data.scope === "SERVICES" && data.current && data.series ? (
                <ServicesBody
                  data={data}
                  versions={versionLoaded === versionKey ? versions : null}
                  versionError={versionError}
                  versionWindow={versionWindow}
                  onWindow={setVersionWindow}
                  versionService={vsId}
                  onVersionService={setVersionService}
                />
              ) : data.profile ? (
                <ProfileBody data={data} />
              ) : data.collection ? (
                <CollectionBody data={data} />
              ) : (
                <EmptyState
                  title="분석할 서비스가 없어요"
                  desc="개인으로 등록한 서비스가 있으면 여기에 성과가 표시돼요."
                />
              )}
              {data.scope !== "PROFILE" && <CampaignMetricsPanel data={data} />}
              <section className={card} aria-label="분석 리포트 내려받기">
                <h3 className={h3}>분석 리포트 내려받기</h3>
                <p className="m-0 mb-3 text-13 text-muted">
                  선택한 대상과 기간({data.period.from} ~ {data.period.to})을
                  화면과 같은 집계로 바로 만들어 드려요. 파일은 서버에 보관하지
                  않고 방문자 식별 정보나 개인별 행동 기록은 들어 있지 않아요.
                </p>
                <div className="flex flex-wrap gap-2">
                  <Button
                    variant="ghost"
                    disabled={exporting !== null}
                    onClick={() => exportAs("pdf")}
                  >
                    {exporting === "pdf" ? "PDF 만드는 중…" : "PDF 분석 리포트"}
                  </Button>
                  <Button
                    variant="ghost"
                    disabled={exporting !== null}
                    onClick={() => exportAs("csv")}
                  >
                    {exporting === "csv" ? "CSV 만드는 중…" : "CSV 내려받기"}
                  </Button>
                </div>
                {exportError && (
                  <Note role="alert" tone="wine" className="mt-3">
                    {exportError}
                  </Note>
                )}
              </section>
              <MetricHelp />
            </div>
          )}
        </>
      )}
    </div>
  );
}
