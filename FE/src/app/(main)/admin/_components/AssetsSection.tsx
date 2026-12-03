"use client";

import { useState, type ReactNode } from "react";
import { adminApi, type AssetRef } from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { AVAILABILITY_LABEL, VISIBILITY_LABEL } from "@/domain/admin";
import type { ReportRef } from "@/domain/report";
import { AdminDetail } from "./AdminDetail";
import { FilterBar, Pill } from "./AdminParts";
import { AdminQuery, AdminTable, dateTime, PageControls } from "./AdminShared";
import type { Go, SectionProps } from "./sections";

const visibilityOptions = (["PUBLIC", "TEMP_HIDDEN", "HIDDEN"] as const).map(
  (value) => ({ value, label: VISIBILITY_LABEL[value] }),
);

const visibilityPill = (value: string) => (
  <Pill tone={value === "PUBLIC" || value === "NORMAL" ? "ok" : "danger"}>
    {VISIBILITY_LABEL[
      (value === "NORMAL" ? "PUBLIC" : value) as keyof typeof VISIBILITY_LABEL
    ] ?? value}
  </Pill>
);

/**
 * 서비스·팀·모음터 관리의 공통 틀. 목록에서 대상을 고르면 기존 대상 상세(미리보기·신고·조치 이력·숨김/복구/삭제)를 그대로 쓴다.
 * 운영진이 제작자의 서비스 일반 정보를 수정하는 기능은 없다.
 */
function ManageFrame({
  go,
  target,
  setTarget,
  above,
  children,
}: {
  go: Go;
  target: ReportRef | undefined;
  setTarget: (t: ReportRef | undefined) => void;
  above?: ReactNode;
  children: ReactNode;
}) {
  const [revision, setRevision] = useState(0);
  if (!target) return <>{children}</>;
  return (
    <div className="grid gap-4">
      {above}
      <AdminDetail
        key={`${target.targetType}:${target.targetId}`}
        target={target}
        revision={revision}
        onClose={() => setTarget(undefined)}
        onSuccess={() => setRevision((v) => v + 1)}
        onSanction={(memberId) => go("members", { memberId })}
      />
    </div>
  );
}

export function ServicesSection({ go }: SectionProps) {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<ReportRef>();
  return (
    <ManageFrame go={go} target={target} setTarget={setTarget}>
      <div className="grid gap-4">
        <p className="m-0 text-13 text-muted">
          <b>운영 상태</b>는 제작자가 정한 운영 중·운영 중지이고,{" "}
          <b>공개 상태</b>는 신고·운영진 조치로 정해지는 제재 상태예요. 둘은
          따로 관리돼요. 서비스 이름·소개 같은 일반 정보는 운영진이 고칠 수
          없어요.
        </p>
        <FilterBar
          fields={[
            {
              name: "q",
              label: "검색",
              type: "text",
              placeholder: "서비스·제작자·팀 이름",
            },
            {
              name: "visibility",
              label: "공개 상태",
              type: "select",
              options: visibilityOptions,
            },
            {
              name: "availability",
              label: "운영 상태",
              type: "select",
              options: [
                { value: "AVAILABLE", label: AVAILABILITY_LABEL.AVAILABLE },
                { value: "UNAVAILABLE", label: AVAILABILITY_LABEL.UNAVAILABLE },
              ],
            },
            { name: "from", label: "등록일(부터)", type: "date" },
            { name: "to", label: "등록일(까지)", type: "date" },
          ]}
          onApply={(v) => {
            setFilters(v);
            setPage(0);
          }}
        />
        <AdminQuery
          key={`${JSON.stringify(filters)}:${page}`}
          load={() => adminApi.services(page, filters)}
        >
          {({ items, hasNext }) => (
            <>
              {items.length ? (
                <AdminTable
                  headings={[
                    "서비스",
                    "제작자",
                    "카테고리",
                    "공개 상태",
                    "운영 상태",
                    "등록일",
                    "신고(미처리/전체)",
                  ]}
                >
                  {items.map((s) => (
                    <tr key={s.id}>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() =>
                            setTarget({
                              targetType: "SERVICE",
                              targetId: String(s.id),
                            })
                          }
                        >
                          {s.name}
                        </Button>
                      </td>
                      <td>
                        {s.owner.name ?? "알 수 없음"}{" "}
                        {s.owner.kind === "TEAM" && <Pill>팀</Pill>}
                      </td>
                      <td>{s.categories.join(", ") || "—"}</td>
                      <td>
                        {visibilityPill(s.visibility)}
                        {s.hiddenReason && (
                          <div className="text-12 text-muted">
                            {s.hiddenReason}
                          </div>
                        )}
                      </td>
                      <td>
                        <Pill
                          tone={s.availability === "AVAILABLE" ? "ok" : "warn"}
                        >
                          {AVAILABILITY_LABEL[s.availability]}
                        </Pill>
                        {s.unavailableReason && (
                          <div className="text-12 text-muted">
                            {s.unavailableReason}
                          </div>
                        )}
                      </td>
                      <td>{dateTime(s.createdAt)}</td>
                      <td>
                        {s.openReports}/{s.totalReports}
                      </td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>조건에 맞는 서비스가 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
      </div>
    </ManageFrame>
  );
}

function AssetItems({ title, items }: { title: string; items: AssetRef[] }) {
  return (
    <div>
      <b>{title}</b>
      {items.length ? (
        <ul className="m-0 pl-5">
          {items.map((a) => (
            <li key={a.id}>
              {a.name} · {visibilityPill(a.visibility)}
            </li>
          ))}
        </ul>
      ) : (
        <span className="text-muted"> 없음</span>
      )}
    </div>
  );
}

function TeamPanel({ id }: { id: number }) {
  return (
    <AdminQuery load={() => adminApi.team(id)}>
      {({ team, members, services, collections }) => (
        <div className={`${boxClass} grid gap-2 p-4 text-14`}>
          <h3 className="m-0 text-16 font-bold">
            {team.name} (@{team.publicId})
          </h3>
          <span>
            팀 프로필 {visibilityPill(team.visibility)} · 구성원{" "}
            {team.memberCount}명 · 서비스 {team.serviceCount}개 · 모음터{" "}
            {team.collectionCount}개
          </span>
          <p className="m-0 text-13 text-muted">
            팀 프로필 제재는 팀 소개·프로필에만 적용돼요. 팀이 소유한
            서비스·모음터는 아래 목록에서 따로 상태를 확인하고 각각 조치해요.
          </p>
          <div>
            <b>구성원</b>
            <ul className="m-0 pl-5">
              {members.map((m) => (
                <li key={m.id}>
                  {m.nickname} (@{m.username}) · {m.role}
                </li>
              ))}
            </ul>
          </div>
          <AssetItems title="소유 서비스" items={services} />
          <AssetItems title="소유 모음터" items={collections} />
        </div>
      )}
    </AdminQuery>
  );
}

export function TeamsSection({ go }: SectionProps) {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<ReportRef>();
  return (
    <ManageFrame
      go={go}
      target={target}
      setTarget={setTarget}
      above={target && <TeamPanel id={Number(target.targetId)} />}
    >
      <div className="grid gap-4">
        <FilterBar
          fields={[
            {
              name: "q",
              label: "검색",
              type: "text",
              placeholder: "팀 이름·공개 아이디·소유자",
            },
            {
              name: "visibility",
              label: "프로필 상태",
              type: "select",
              options: visibilityOptions,
            },
            { name: "from", label: "생성일(부터)", type: "date" },
            { name: "to", label: "생성일(까지)", type: "date" },
          ]}
          onApply={(v) => {
            setFilters(v);
            setPage(0);
          }}
        />
        <AdminQuery
          key={`${JSON.stringify(filters)}:${page}`}
          load={() => adminApi.teams(page, filters)}
        >
          {({ items, hasNext }) => (
            <>
              {items.length ? (
                <AdminTable
                  headings={[
                    "팀",
                    "프로필 상태",
                    "구성원",
                    "서비스",
                    "모음터",
                    "생성일",
                    "미처리 신고",
                  ]}
                >
                  {items.map((t) => (
                    <tr key={t.id}>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() =>
                            setTarget({
                              targetType: "TEAM",
                              targetId: String(t.id),
                            })
                          }
                        >
                          {t.name} (@{t.publicId})
                        </Button>
                      </td>
                      <td>{visibilityPill(t.visibility)}</td>
                      <td>{t.memberCount}</td>
                      <td>{t.serviceCount}</td>
                      <td>{t.collectionCount}</td>
                      <td>{dateTime(t.createdAt)}</td>
                      <td>{t.openReports}</td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>조건에 맞는 팀이 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
      </div>
    </ManageFrame>
  );
}

function CollectionPanel({ id }: { id: number }) {
  return (
    <AdminQuery load={() => adminApi.collection(id)}>
      {({ collection, services }) => (
        <div className={`${boxClass} grid gap-2 p-4 text-14`}>
          <h3 className="m-0 text-16 font-bold">{collection.title}</h3>
          <span>
            소유자 {collection.owner.name ?? "알 수 없음"}
            {collection.owner.kind === "TEAM" && " (팀)"} · 작성자 설정{" "}
            {collection.visibility === "PUBLIC" ? "공개" : "비공개"} · 운영 상태{" "}
            {visibilityPill(collection.moderationStatus)}
          </span>
          <AssetItems title="포함된 서비스" items={services} />
        </div>
      )}
    </AdminQuery>
  );
}

export function CollectionsSection({ go }: SectionProps) {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<ReportRef>();
  return (
    <ManageFrame
      go={go}
      target={target}
      setTarget={setTarget}
      above={target && <CollectionPanel id={Number(target.targetId)} />}
    >
      <div className="grid gap-4">
        <FilterBar
          fields={[
            {
              name: "q",
              label: "검색",
              type: "text",
              placeholder: "모음터·소유자 이름",
            },
            {
              name: "visibility",
              label: "작성자 공개 설정",
              type: "select",
              options: [
                { value: "PUBLIC", label: "공개" },
                { value: "PRIVATE", label: "비공개" },
              ],
            },
            {
              name: "moderation",
              label: "운영 상태",
              type: "select",
              options: [
                { value: "NORMAL", label: "정상" },
                { value: "TEMP_HIDDEN", label: "임시 비공개" },
                { value: "HIDDEN", label: "최종 비공개" },
              ],
            },
            { name: "from", label: "생성일(부터)", type: "date" },
            { name: "to", label: "생성일(까지)", type: "date" },
          ]}
          onApply={(v) => {
            setFilters(v);
            setPage(0);
          }}
        />
        <AdminQuery
          key={`${JSON.stringify(filters)}:${page}`}
          load={() => adminApi.collections(page, filters)}
        >
          {({ items, hasNext }) => (
            <>
              {items.length ? (
                <AdminTable
                  headings={[
                    "모음터",
                    "소유자",
                    "작성자 설정",
                    "운영 상태",
                    "서비스 수",
                    "생성일",
                    "미처리 신고",
                  ]}
                >
                  {items.map((c) => (
                    <tr key={c.id}>
                      <td>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() =>
                            setTarget({
                              targetType: "COLLECTION",
                              targetId: String(c.id),
                            })
                          }
                        >
                          {c.title}
                        </Button>
                      </td>
                      <td>
                        {c.owner.name ?? "알 수 없음"}{" "}
                        {c.owner.kind === "TEAM" && <Pill>팀</Pill>}
                      </td>
                      <td>{c.visibility === "PUBLIC" ? "공개" : "비공개"}</td>
                      <td>{visibilityPill(c.moderationStatus)}</td>
                      <td>{c.itemCount}</td>
                      <td>{dateTime(c.createdAt)}</td>
                      <td>{c.openReports}</td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>조건에 맞는 모음터가 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
      </div>
    </ManageFrame>
  );
}
