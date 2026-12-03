"use client";

import { useState } from "react";
import { adminApi } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import {
  REPORT_FILTER_OPTIONS,
  REPORT_STATUS_LABEL,
  type ReportStatusFilter,
} from "@/domain/admin";
import {
  REPORT_TARGET_LABELS,
  reportKey,
  type ReportRef,
} from "@/domain/report";
import { AdminDetail } from "./AdminDetail";
import { FilterBar, Pill } from "./AdminParts";
import {
  AdminQuery,
  AdminTable,
  dateTime,
  PageControls,
  targetName,
} from "./AdminShared";
import type { SectionProps } from "./sections";

const typeOptions = (
  Object.keys(REPORT_TARGET_LABELS) as (keyof typeof REPORT_TARGET_LABELS)[]
).map((value) => ({ value, label: REPORT_TARGET_LABELS[value] }));

/**
 * 통합 신고 관리. 모든 신고 대상(서비스·리뷰·댓글·프로필·팀·모음터·소통터 게시글·의견·관련 서비스 첨부)을 대상별로 묶어 보고,
 * 임시 비공개이면서 미처리인 대상이 먼저 나온다. 신고자 정보는 어디에도 보이지 않는다.
 * 소통터 게시글·의견·첨부는 신고가 쌓여도 자동으로 숨겨지지 않고 이 대기열에서 운영진이 처리한다.
 */
export function ReportsSection({ preset, go }: SectionProps) {
  const [tab, setTab] = useState<"groups" | "hidden">(
    preset.tab === "hidden" ? "hidden" : "groups",
  );
  const [filters, setFilters] = useState<Record<string, string>>({
    status: preset.status ?? "ACTIVE",
  });
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<ReportRef>();
  const [revision, setRevision] = useState(0);
  const [notice, setNotice] = useState("");
  if (target)
    return (
      <AdminDetail
        key={reportKey(target)}
        target={target}
        revision={revision}
        onClose={() => setTarget(undefined)}
        onSuccess={() => {
          setRevision((v) => v + 1);
          setNotice("조치를 기록했어요.");
        }}
        onSanction={(memberId) => go("members", { memberId })}
      />
    );
  const status = (filters.status || "ACTIVE") as ReportStatusFilter;
  return (
    <div className="grid gap-4">
      <div className="flex flex-wrap gap-2" role="group" aria-label="신고 보기">
        {(
          [
            ["groups", "신고 대상 목록"],
            ["hidden", "임시 비공개 대상"],
          ] as const
        ).map(([value, label]) => (
          <Button
            key={value}
            size="sm"
            variant={tab === value ? "primary" : "ghost"}
            aria-pressed={tab === value}
            onClick={() => {
              setTab(value);
              setPage(0);
            }}
          >
            {label}
          </Button>
        ))}
      </div>
      {notice && (
        <p className="m-0 text-14 text-navy" role="status">
          {notice}
        </p>
      )}
      {tab === "hidden" ? (
        <AdminQuery
          key={`hidden:${page}:${revision}`}
          load={() => adminApi.temporarilyHidden(page)}
        >
          {({ items, hasNext }) => (
            <>
              {items.length ? (
                <AdminTable
                  headings={["대상", "미리보기 제목", "임시 비공개 사유"]}
                >
                  {items.map(({ target: t, preview }) => (
                    <tr key={reportKey(t)}>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => setTarget(t)}
                        >
                          {targetName(t)}
                        </Button>
                      </td>
                      <td>{preview.title}</td>
                      <td>{preview.hiddenReason ?? "—"}</td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>이 페이지에 임시 비공개 대상이 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
      ) : (
        <>
          <FilterBar
            initial={{ status: status }}
            fields={[
              {
                name: "status",
                label: "처리 상태",
                type: "select",
                options: REPORT_FILTER_OPTIONS.map(({ value, label }) => ({
                  value,
                  label,
                })),
              },
              {
                name: "type",
                label: "대상 종류",
                type: "select",
                options: typeOptions,
              },
            ]}
            onApply={(v) => {
              setFilters({ ...v, status: v.status || "ACTIVE" });
              setPage(0);
            }}
          />
          <AdminQuery
            key={`${JSON.stringify(filters)}:${page}:${revision}`}
            load={() =>
              adminApi.reports(page, status === "ACTIVE", {
                status,
                type: filters.type,
              })
            }
          >
            {({ groups, pendingCount, reviewingCount }) => (
              <>
                <p className="m-0 font-bold">
                  전체 미처리 신고 {pendingCount}건 · 검토 중인 대상{" "}
                  {reviewingCount}개
                </p>
                {groups.items.length ? (
                  <AdminTable
                    headings={[
                      "대상",
                      "처리 상태",
                      "신고 건수",
                      "대기 건수",
                      "최근 신고",
                    ]}
                  >
                    {groups.items.map((group) => (
                      <tr key={reportKey(group.target)}>
                        <td>
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => setTarget(group.target)}
                          >
                            {targetName(group.target)}
                          </Button>
                          {group.title && (
                            <div className="text-12 text-muted">
                              {group.title}
                            </div>
                          )}
                          {group.temporarilyHidden && (
                            <Pill tone="danger">임시 비공개</Pill>
                          )}
                        </td>
                        <td>
                          <Pill
                            tone={
                              group.status === "DONE"
                                ? "ok"
                                : group.status === "REVIEWING"
                                  ? "warn"
                                  : "danger"
                            }
                          >
                            {REPORT_STATUS_LABEL[group.status]}
                          </Pill>
                        </td>
                        <td>{group.reportCount}</td>
                        <td>{group.pendingCount}</td>
                        <td>{dateTime(group.latestAt)}</td>
                      </tr>
                    ))}
                  </AdminTable>
                ) : (
                  <p>이 조건에 맞는 신고가 없어요.</p>
                )}
                <PageControls
                  page={page}
                  hasNext={groups.hasNext}
                  change={setPage}
                />
              </>
            )}
          </AdminQuery>
        </>
      )}
    </div>
  );
}
