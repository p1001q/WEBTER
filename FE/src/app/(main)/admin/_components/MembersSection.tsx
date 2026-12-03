"use client";

import { useState } from "react";
import {
  adminApi,
  type MemberDetail,
  type Sanction,
} from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { ACCOUNT_STATUS_LABEL, VISIBILITY_LABEL } from "@/domain/admin";
import { AdminActionForm } from "./AdminActionForm";
import { FilterBar, Pill, ReasonForm } from "./AdminParts";
import {
  actionName,
  AdminQuery,
  AdminTable,
  dateTime,
  PageControls,
  sanctionLabels,
} from "./AdminShared";
import type { SectionProps } from "./sections";

const statusOptions = (
  Object.keys(ACCOUNT_STATUS_LABEL) as (keyof typeof ACCOUNT_STATUS_LABEL)[]
).map((value) => ({ value, label: ACCOUNT_STATUS_LABEL[value] }));

export function MembersSection({ preset }: SectionProps) {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(0);
  const [memberId, setMemberId] = useState(preset.memberId ?? "");
  const [revision, setRevision] = useState(0);
  if (memberId)
    return (
      <MemberDetailPanel
        key={`${memberId}:${revision}`}
        id={memberId}
        onClose={() => setMemberId("")}
        onChanged={() => setRevision((v) => v + 1)}
      />
    );
  return (
    <div className="grid gap-4">
      <p className="m-0 text-13 text-muted">
        닉네임·공개 아이디로 찾거나, 이메일은 전체 주소가 정확히 같을 때만
        찾아요. 개인 저장 폴더·비공개 행동 이력은 볼 수 없고, 사용자 계정으로
        대신 접속하는 기능도 없어요.
      </p>
      <FilterBar
        fields={[
          {
            name: "q",
            label: "검색",
            type: "text",
            placeholder: "닉네임·아이디·이메일",
          },
          {
            name: "status",
            label: "계정 상태",
            type: "select",
            options: statusOptions,
          },
          { name: "from", label: "가입일(부터)", type: "date" },
          { name: "to", label: "가입일(까지)", type: "date" },
        ]}
        onApply={(values) => {
          setFilters(values);
          setPage(0);
        }}
      />
      <AdminQuery
        key={`${JSON.stringify(filters)}:${page}`}
        load={() => adminApi.members(page, filters)}
      >
        {({ items, hasNext }) => (
          <>
            {items.length ? (
              <AdminTable
                headings={[
                  "회원",
                  "상태",
                  "가입일",
                  "등록 서비스",
                  "미처리 신고",
                ]}
              >
                {items.map((m) => (
                  <tr key={m.id}>
                    <td>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => setMemberId(m.id)}
                      >
                        {m.nickname} (@{m.username})
                      </Button>
                      {m.role === "ADMIN" && <Pill>운영진</Pill>}
                    </td>
                    <td>
                      <Pill
                        tone={m.accountStatus === "ACTIVE" ? "ok" : "danger"}
                      >
                        {ACCOUNT_STATUS_LABEL[m.accountStatus]}
                      </Pill>
                    </td>
                    <td>{dateTime(m.createdAt)}</td>
                    <td>{m.serviceCount}</td>
                    <td>{m.openReports}</td>
                  </tr>
                ))}
              </AdminTable>
            ) : (
              <p>조건에 맞는 회원이 없어요.</p>
            )}
            <PageControls page={page} hasNext={hasNext} change={setPage} />
          </>
        )}
      </AdminQuery>
    </div>
  );
}

function MemberDetailPanel({
  id,
  onClose,
  onChanged,
}: {
  id: string;
  onClose: () => void;
  onChanged: () => void;
}) {
  const [releasing, setReleasing] = useState(false);
  const [notice, setNotice] = useState("");
  return (
    <section className="grid gap-4" aria-label="회원 상세">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="m-0 text-20 font-bold">회원 상세</h2>
        <Button variant="ghost" size="sm" onClick={onClose}>
          목록으로
        </Button>
      </div>
      {notice && (
        <p className="m-0 text-14 text-navy" role="status">
          {notice}
        </p>
      )}
      <AdminQuery load={() => adminApi.member(id)}>
        {(m: MemberDetail) => (
          <>
            <div className={`${boxClass} grid gap-2 p-4 text-14`}>
              <div className="flex flex-wrap items-center gap-2">
                <h3 className="m-0 text-18 font-bold">
                  {m.nickname} (@{m.username})
                </h3>
                <Pill tone={m.accountStatus === "ACTIVE" ? "ok" : "danger"}>
                  {ACCOUNT_STATUS_LABEL[m.accountStatus]}
                </Pill>
                {m.role === "ADMIN" && <Pill>운영진</Pill>}
              </div>
              <span className="break-all text-13 text-muted">
                회원 ID {m.id}
              </span>
              {m.bio && <p className="m-0">{m.bio}</p>}
              <span>
                가입 {dateTime(m.createdAt)} · 프로필{" "}
                {VISIBILITY_LABEL[
                  m.visibility as keyof typeof VISIBILITY_LABEL
                ] ?? m.visibility}
                {m.maskedEmail && ` · 이메일 ${m.maskedEmail}`}
              </span>
              {m.restrictionReason && (
                <span>제한 사유: {m.restrictionReason}</span>
              )}
              <span>
                게시글 {m.communityPosts}개 · 신고 {m.totalReports}건(미처리{" "}
                {m.openReports}건)
              </span>
              <div>
                <b>소속 팀</b>
                {m.teams.length ? (
                  <ul className="m-0 pl-5">
                    {m.teams.map((t) => (
                      <li key={t.id}>
                        {t.name} (@{t.publicId}) · {t.role}
                      </li>
                    ))}
                  </ul>
                ) : (
                  <span className="text-muted"> 없음</span>
                )}
              </div>
              <AssetList title="등록 서비스" items={m.services} />
              <AssetList title="모음터" items={m.collections} />
            </div>

            {m.role !== "ADMIN" ? (
              <>
                <AdminActionForm<Sanction>
                  title="회원 제재 지정"
                  options={(Object.keys(sanctionLabels) as Sanction[]).map(
                    (value) => ({
                      value,
                      label: sanctionLabels[value],
                    }),
                  )}
                  submit={(action, reason, confirmed) =>
                    adminApi.sanction(m.id, action, reason, confirmed)
                  }
                  confirm={(action) =>
                    action === "SUSPENDED" ? (
                      <div className="grid gap-2 text-14">
                        <p className="m-0">
                          <b>{m.nickname}</b> 회원의 계정 이용을 제한해요.
                          서비스 등록·리뷰·댓글·소통터 글쓰기 같은 쓰기 기능이
                          막히고, 사유가 회원에게 알림으로 전달돼요.
                        </p>
                        <p className="m-0 text-13 text-muted">
                          제한된 회원도 본인의 제재 내역 확인과 이의 제기는 할
                          수 있어요. 제재는 아래에서 해제할 수 있고, 조치 이력에
                          남아요.
                        </p>
                      </div>
                    ) : null
                  }
                  onSuccess={() => {
                    setNotice("제재를 기록하고 회원에게 알렸어요.");
                    onChanged();
                  }}
                />
                {m.accountStatus !== "ACTIVE" &&
                  (releasing ? (
                    <ReasonForm
                      label="제재 해제 사유"
                      submitLabel="제재 해제"
                      onSubmit={async (reason) => {
                        await adminApi.releaseSanction(m.id, reason);
                        setNotice("제재를 해제하고 회원에게 알렸어요.");
                        onChanged();
                      }}
                      onCancel={() => setReleasing(false)}
                    />
                  ) : (
                    <div>
                      <Button
                        variant="ghost"
                        onClick={() => setReleasing(true)}
                      >
                        제재 해제
                      </Button>
                    </div>
                  ))}
              </>
            ) : (
              <p className="m-0 text-13 text-muted">
                운영진 계정은 여기에서 제재할 수 없어요. 운영진 권한은 개발자가
                데이터베이스에서 직접 지정·회수해요.
              </p>
            )}

            <div className={`${boxClass} grid gap-2 p-4 text-14`}>
              <h3 className="m-0 text-16 font-bold">제재·조치 이력</h3>
              {m.sanctions.length ? (
                <ul className="m-0 grid gap-1 pl-5">
                  {m.sanctions.map((s, i) => (
                    <li key={`${s.createdAt}:${i}`}>
                      <b>{actionName(s.type)}</b> · {dateTime(s.createdAt)} ·{" "}
                      <span className="whitespace-pre-wrap [overflow-wrap:anywhere]">
                        {s.reason}
                      </span>
                    </li>
                  ))}
                </ul>
              ) : (
                <span className="text-muted">이력이 없어요.</span>
              )}
            </div>
          </>
        )}
      </AdminQuery>
    </section>
  );
}

function AssetList({
  title,
  items,
}: {
  title: string;
  items: {
    id: string;
    name: string;
    visibility: string;
    availability: string;
  }[];
}) {
  return (
    <div>
      <b>{title}</b>
      {items.length ? (
        <ul className="m-0 pl-5">
          {items.map((a) => (
            <li key={a.id}>
              {a.name} ·{" "}
              {VISIBILITY_LABEL[
                a.visibility as keyof typeof VISIBILITY_LABEL
              ] ?? a.visibility}
            </li>
          ))}
        </ul>
      ) : (
        <span className="text-muted"> 없음</span>
      )}
    </div>
  );
}
