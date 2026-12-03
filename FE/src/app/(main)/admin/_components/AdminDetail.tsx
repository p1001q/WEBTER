"use client";

import { useState } from "react";
import {
  adminApi,
  type ModerationDecision,
  type ReportDetail,
} from "@/api/real/adminApi";
import { toApiError } from "@/api/errors";
import { boxClass } from "@/components/ui/box";
import { Button } from "@/components/ui/Button";
import {
  DELETE_UNAVAILABLE_TARGETS,
  describeState,
  REPORT_STATUS_LABEL,
} from "@/domain/admin";
import type { ReportRef } from "@/domain/report";
import { AdminActionForm } from "./AdminActionForm";
import { Pill, StateLines } from "./AdminParts";
import {
  actionName,
  AdminQuery,
  AdminTable,
  dateTime,
  decisionLabels,
  PageControls,
  reasonName,
  targetName,
  visibilityLabels,
} from "./AdminShared";

const statuses = { OPEN: "대기", RESOLVED: "처리", DISMISSED: "기각" };

function availableActions({ target, preview, pendingCount }: ReportDetail) {
  const values: ModerationDecision[] = [];
  if (preview) {
    if (preview.visibility !== "PUBLIC") values.push("RESTORE");
    if (preview.visibility !== "HIDDEN") values.push("HIDE");
    if (!DELETE_UNAVAILABLE_TARGETS.has(target.targetType))
      values.push("DELETE");
  }
  if (pendingCount) values.push("DISMISS");
  return values.map((value) => ({ value, label: decisionLabels[value] }));
}

/** 영구 삭제 전에 함께 사라지는 연결 데이터와 남는 기록을 보여 준다 */
function DeleteImpactView({ target }: { target: ReportRef }) {
  return (
    <AdminQuery load={() => adminApi.deleteImpact(target)}>
      {(impact) => (
        <div className="grid gap-2 text-14">
          <p className="m-0">
            <b>{impact.title}</b>을(를) 영구 삭제해요. 삭제하면 복구할 수
            없어요.
          </p>
          <ul className="m-0 pl-5">
            {impact.items.map((item) => (
              <li key={item.label}>
                {item.label}: {item.count.toLocaleString("ko-KR")}건
              </li>
            ))}
          </ul>
          <p className="m-0 text-13 text-muted">
            삭제 사유와 조치 전후 상태는 조치 이력에 남아요.
          </p>
        </div>
      )}
    </AdminQuery>
  );
}

export function AdminDetail({
  target,
  revision,
  onClose,
  onSuccess,
  onSanction,
}: {
  target: ReportRef;
  revision: number;
  onClose: () => void;
  onSuccess: () => void;
  onSanction: (memberId: string) => void;
}) {
  const [page, setPage] = useState(0);
  const [error, setError] = useState("");
  return (
    <section className="grid gap-4" aria-label="신고 상세">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="m-0 text-20 font-bold">대상 상세</h2>
        <Button variant="ghost" size="sm" onClick={onClose}>
          목록으로
        </Button>
      </div>
      <AdminQuery
        key={`${page}:${revision}`}
        load={() => adminApi.detail(target, page)}
      >
        {(detail) => {
          const { preview, reports } = detail;
          const options = availableActions(detail);
          return (
            <>
              <div className={`${boxClass} grid gap-2 p-4`}>
                <div className="flex flex-wrap items-center gap-2">
                  <h3 className="m-0 text-18 font-bold">
                    {preview?.title ?? "삭제되었거나 확인할 수 없는 대상"}
                  </h3>
                  <Pill
                    tone={
                      detail.status === "DONE"
                        ? "ok"
                        : detail.status === "REVIEWING"
                          ? "warn"
                          : "danger"
                    }
                  >
                    {detail.reportCount
                      ? REPORT_STATUS_LABEL[detail.status]
                      : "신고 없음"}
                  </Pill>
                  {detail.status === "WAITING" && detail.pendingCount > 0 && (
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() =>
                        adminApi
                          .startReview(target)
                          .then(() => onSuccess())
                          .catch((e: unknown) =>
                            setError(toApiError(e).message),
                          )
                      }
                    >
                      검토 시작
                    </Button>
                  )}
                </div>
                {error && (
                  <p className="m-0 text-wine" role="alert">
                    {error}
                  </p>
                )}
                <span className="break-all text-13 text-muted">
                  {targetName(target)}
                </span>
                {preview && (
                  <>
                    <p className="m-0 whitespace-pre-wrap [overflow-wrap:anywhere]">
                      {preview.content}
                    </p>
                    <span>
                      {visibilityLabels[preview.visibility]}
                      {preview.hiddenReason && ` · ${preview.hiddenReason}`}
                    </span>
                    {preview.serviceId && (
                      <span className="text-13 text-muted">
                        서비스 ID {preview.serviceId}
                      </span>
                    )}
                    {preview.authorId && (
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="break-all text-13 text-muted">
                          작성 회원 {preview.authorId}
                        </span>
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() => onSanction(preview.authorId!)}
                        >
                          작성 회원 관리
                        </Button>
                      </div>
                    )}
                  </>
                )}
                <strong>
                  신고 {detail.reportCount}건 · 대기 {detail.pendingCount}건
                </strong>
                <ul className="m-0 flex flex-wrap gap-3 p-0">
                  {detail.reasons.map(({ reason, count }) => (
                    <li className="list-none text-13 text-muted" key={reason}>
                      {reasonName(reason)} {count}건
                    </li>
                  ))}
                </ul>
                {target.targetType === "TEAM" && (
                  <p className="m-0 text-13 text-muted">
                    팀 프로필 제재는 팀 소개·프로필에만 적용돼요. 팀이 소유한
                    서비스·컬렉션의 상태는 따로 관리하며 자동으로 바뀌지 않아요.
                  </p>
                )}
                {target.targetType === "POST_SERVICE" && (
                  <p className="m-0 text-13 text-muted">
                    첨부 조치는 게시글과의 연결에만 적용돼요. 원본 서비스의 공개
                    상태·제재에는 영향이 없어요.
                  </p>
                )}
              </div>
              {options.length > 0 && (
                <AdminActionForm
                  title="대상 조치"
                  options={options}
                  submit={(action, reason, confirmed) =>
                    adminApi.resolve(target, action, reason, confirmed)
                  }
                  confirm={(action) =>
                    action === "DELETE" ? (
                      <DeleteImpactView target={target} />
                    ) : null
                  }
                  onSuccess={() => {
                    setPage(0);
                    onSuccess();
                  }}
                />
              )}
              {detail.actions.length > 0 && (
                <div className={`${boxClass} grid gap-3 p-4`}>
                  <h3 className="m-0 text-16 font-bold">이 대상의 조치 이력</h3>
                  {detail.actions.map((action) => (
                    <div key={action.id} className="grid gap-1 text-14">
                      <span>
                        <b>{actionName(action.type)}</b> ·{" "}
                        {dateTime(action.createdAt)} ·{" "}
                        {action.automatic
                          ? "자동"
                          : (action.actorName ??
                            action.actorId ??
                            "탈퇴한 운영진")}
                      </span>
                      <span className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                        {action.reason}
                      </span>
                      <StateLines
                        title="변경 전"
                        lines={describeState(action.before)}
                      />
                      <StateLines
                        title="변경 후"
                        lines={describeState(action.after)}
                      />
                    </div>
                  ))}
                </div>
              )}
              {reports.items.length > 0 && (
                <AdminTable
                  headings={["신고 사유", "상태", "접수 시각", "조치 사유"]}
                >
                  {reports.items.map((entry) => (
                    <tr key={entry.id}>
                      <td>
                        {reasonName(entry.reason)}
                        {entry.detail && (
                          <p className="mb-0 whitespace-pre-wrap [overflow-wrap:anywhere]">
                            {entry.detail}
                          </p>
                        )}
                      </td>
                      <td>{statuses[entry.status]}</td>
                      <td>{dateTime(entry.createdAt)}</td>
                      <td className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                        {entry.resolutionNote ?? "—"}
                      </td>
                    </tr>
                  ))}
                </AdminTable>
              )}
              <PageControls
                page={page}
                hasNext={reports.hasNext}
                change={setPage}
              />
            </>
          );
        }}
      </AdminQuery>
    </section>
  );
}
