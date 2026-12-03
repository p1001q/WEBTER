"use client";

import { useState } from "react";
import { toApiError } from "@/api/errors";
import {
  adminApi,
  type AdminCampaign,
  type TagCount,
} from "@/api/real/adminApi";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { VISIBILITY_LABEL } from "@/domain/admin";
import { TAG_SUGGESTIONS } from "@/domain/tagSuggestions";
import type { CategoryId } from "@/api/types";
import { FilterBar, Pill, ReasonForm } from "./AdminParts";
import { AdminQuery, AdminTable, dateTime, PageControls } from "./AdminShared";

/**
 * 카테고리·태그 현황(조회 전용). 카테고리별 서비스 수와 실제 사용 빈도를 보여 줘요.
 * 인기 태그 순위는 실제 사용 수로 자동 계산되며 운영진이 바꿀 수 없어요. 카테고리 추가·삭제와 태그 병합은 없어요.
 */
export function TaxonomySection() {
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [tag, setTag] = useState<TagCount>();
  return (
    <div className="grid gap-5">
      <AdminQuery load={() => adminApi.categories()}>
        {({ categories, totalServices }) => (
          <section className="grid gap-3" aria-label="카테고리별 서비스 수">
            <h2 className="m-0 text-18 font-bold">카테고리별 등록 서비스 수</h2>
            <p className="m-0 text-13 text-muted">
              전체 등록 서비스 {totalServices.toLocaleString("ko-KR")}개. 한
              서비스가 여러 카테고리에 속할 수 있어 합계와 다를 수 있어요.
            </p>
            <AdminTable
              headings={[
                "카테고리",
                "등록 서비스",
                "공개 서비스",
                "고정 추천 태그",
              ]}
            >
              {categories.map((c) => (
                <tr key={c.id}>
                  <td>{c.name}</td>
                  <td>{c.services}</td>
                  <td>{c.publicServices}</td>
                  <td className="text-13 text-muted">
                    {(TAG_SUGGESTIONS[c.code as CategoryId] ?? []).join(
                      " · ",
                    ) || "—"}
                  </td>
                </tr>
              ))}
            </AdminTable>
          </section>
        )}
      </AdminQuery>
      <section className="grid gap-3" aria-label="태그 사용 빈도">
        <h2 className="m-0 text-18 font-bold">실제 등록 태그</h2>
        <FilterBar
          fields={[
            {
              name: "q",
              label: "태그 검색",
              type: "text",
              placeholder: "태그 이름",
            },
          ]}
          onApply={(v) => {
            setQ(v.q ?? "");
            setPage(0);
            setTag(undefined);
          }}
        />
        <AdminQuery
          key={`${q}:${page}`}
          load={() => adminApi.tags(page, q || undefined)}
        >
          {({ items, hasNext }) => (
            <>
              {items.length ? (
                <AdminTable
                  headings={[
                    "태그",
                    "공개 서비스",
                    "전체 서비스",
                    "관련 서비스",
                  ]}
                >
                  {items.map((t) => (
                    <tr key={t.id}>
                      <td>#{t.name}</td>
                      <td>{t.publicServices}</td>
                      <td>{t.services}</td>
                      <td>
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() => setTag(t)}
                        >
                          보기
                        </Button>
                      </td>
                    </tr>
                  ))}
                </AdminTable>
              ) : (
                <p>등록된 태그가 없어요.</p>
              )}
              <PageControls page={page} hasNext={hasNext} change={setPage} />
            </>
          )}
        </AdminQuery>
        {tag && (
          <TagServices
            key={tag.id}
            tag={tag}
            onClose={() => setTag(undefined)}
          />
        )}
      </section>
    </div>
  );
}

function TagServices({ tag, onClose }: { tag: TagCount; onClose: () => void }) {
  const [page, setPage] = useState(0);
  return (
    <div className={`${boxClass} grid gap-2 p-4`}>
      <div className="flex items-center justify-between gap-3">
        <h3 className="m-0 text-16 font-bold">#{tag.name} 관련 서비스</h3>
        <Button size="sm" variant="ghost" onClick={onClose}>
          닫기
        </Button>
      </div>
      <AdminQuery key={page} load={() => adminApi.tagServices(tag.id, page)}>
        {({ items, hasNext }) => (
          <>
            <ul className="m-0 pl-5 text-14">
              {items.map((s) => (
                <li key={s.id}>
                  {s.name} ·{" "}
                  {VISIBILITY_LABEL[
                    s.visibility as keyof typeof VISIBILITY_LABEL
                  ] ?? s.visibility}
                </li>
              ))}
            </ul>
            <PageControls page={page} hasNext={hasNext} change={setPage} />
          </>
        )}
      </AdminQuery>
    </div>
  );
}

const CAMPAIGN_STATUS: Record<string, string> = {
  ACTIVE: "진행 중",
  INACTIVE: "제작자가 끔",
  ENDED: "종료",
  ADMIN_DISABLED: "운영진이 비활성화",
  EXPIRED: "만료",
};

/**
 * 캠페인 조회와 악성 캠페인 강제 비활성화. 비활성화는 캠페인의 링크·QR 코드·신규 귀속에만 적용되고, 정상 기본 공유 주소와
 * 연결된 서비스·컬렉션에는 영향이 없어요. 제작자는 운영진이 막은 캠페인을 직접 다시 켤 수 없어요.
 */
export function CampaignsSection() {
  const [filters, setFilters] = useState<Record<string, string>>({});
  const [revision, setRevision] = useState(0);
  const [acting, setActing] = useState<{
    campaign: AdminCampaign;
    scope: "campaign" | "qr";
  }>();
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const run = async (task: () => Promise<unknown>, done: string) => {
    setError("");
    try {
      await task();
      setNotice(done);
      setActing(undefined);
      setRevision((v) => v + 1);
    } catch (e) {
      setError(toApiError(e).message);
    }
  };
  return (
    <div className="grid gap-4">
      <FilterBar
        fields={[
          {
            name: "campaignId",
            label: "캠페인 번호",
            type: "text",
            placeholder: "예: 12",
          },
          {
            name: "ownerId",
            label: "소유 회원 ID",
            type: "text",
            placeholder: "회원 UUID",
          },
        ]}
        onApply={(v) => {
          setFilters(v);
          setNotice("");
        }}
      />
      {notice && (
        <p className="m-0 text-14 text-navy" role="status">
          {notice}
        </p>
      )}
      {error && (
        <p className="m-0 text-wine" role="alert">
          {error}
        </p>
      )}
      {acting && (
        <ReasonForm
          label={`${acting.scope === "qr" ? "QR 코드" : "캠페인"} 강제 비활성화 사유(조치 이력에 남아요)`}
          submitLabel="비활성화"
          danger
          onSubmit={(reason) =>
            run(
              () =>
                acting.scope === "qr"
                  ? adminApi.disableCampaignQr(acting.campaign.id, reason)
                  : adminApi.disableCampaign(acting.campaign.id, reason),
              "비활성화하고 이력에 기록했어요.",
            )
          }
          onCancel={() => setActing(undefined)}
        />
      )}
      <AdminQuery
        key={`${JSON.stringify(filters)}:${revision}`}
        load={() =>
          adminApi.campaigns({
            campaignId: filters.campaignId
              ? Number(filters.campaignId)
              : undefined,
            ownerId: filters.ownerId || undefined,
            limit: 100,
          })
        }
      >
        {(items) =>
          items.length ? (
            <AdminTable
              headings={[
                "캠페인",
                "연결 자산",
                "상태",
                "QR 코드",
                "발급일",
                "조치",
              ]}
            >
              {items.map((c) => (
                <tr key={c.id}>
                  <td>
                    #{c.id} {c.name}
                    <div className="text-12 text-muted break-all">
                      소유 {c.ownerId}
                    </div>
                  </td>
                  <td>
                    {c.targetType === "SERVICE" ? "서비스" : "컬렉션"}{" "}
                    {c.targetId}
                  </td>
                  <td>
                    <Pill
                      tone={
                        c.status === "ACTIVE"
                          ? "ok"
                          : c.status === "ADMIN_DISABLED"
                            ? "danger"
                            : "neutral"
                      }
                    >
                      {CAMPAIGN_STATUS[c.status] ?? c.status}
                    </Pill>
                  </td>
                  <td>
                    <Pill tone={c.qrAdminDisabled ? "danger" : "neutral"}>
                      {CAMPAIGN_STATUS[c.qrStatus] ?? c.qrStatus}
                    </Pill>
                  </td>
                  <td>{dateTime(c.createdAt)}</td>
                  <td className="whitespace-nowrap">
                    {c.adminDisabledAt ? (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() =>
                          run(
                            () => adminApi.enableCampaign(c.id),
                            "비활성화를 해제하고 이력에 기록했어요.",
                          )
                        }
                      >
                        비활성화 해제
                      </Button>
                    ) : (
                      <Button
                        size="sm"
                        variant="danger"
                        onClick={() =>
                          setActing({ campaign: c, scope: "campaign" })
                        }
                      >
                        강제 비활성화
                      </Button>
                    )}{" "}
                    {c.qrAdminDisabled ? (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() =>
                          run(
                            () => adminApi.enableCampaignQr(c.id),
                            "QR 코드 비활성화를 해제하고 이력에 기록했어요.",
                          )
                        }
                      >
                        QR 코드 해제
                      </Button>
                    ) : (
                      <Button
                        size="sm"
                        variant="ghost"
                        onClick={() => setActing({ campaign: c, scope: "qr" })}
                      >
                        QR 코드만 비활성화
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </AdminTable>
          ) : (
            <p>조건에 맞는 캠페인이 없어요.</p>
          )
        }
      </AdminQuery>
    </div>
  );
}
