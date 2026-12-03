"use client";

import { useEffect, useState } from "react";
import { communityApi, type PostDetail } from "@/api/community";
import { realAuth } from "@/api/auth/config";
import { failureText, toApiError } from "@/api/errors";
import { fetchSearchPage } from "@/api/real/serviceSearchApi";
import type { Service } from "@/api/types";
import { AuthorChip } from "@/components/community/AuthorChip";
import { ReportButton } from "@/components/modals/ReportButton";
import { Button } from "@/components/ui/Button";
import { inputClass } from "@/components/ui/field";
import { MiniButton } from "@/components/ui/MiniButton";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";
import { ATTACH_PER_MEMBER } from "@/domain/community";
import { FILTER_DEFAULT } from "@/domain/filter";
import { useWt } from "@/providers/context";

/**
 * 사용자 게시판의 관련 서비스. 기존 서비스를 검색해 승인 없이 붙인다(회원당 글마다 최대 3개, 같은 서비스는 한 번만).
 * 제거는 첨부자·글 작성자·운영진이 하며 연결만 지우고 서비스에는 영향을 주지 않는다. 부적절한 첨부는 신고할 수 있다.
 */
export function RelatedServices({
  post,
  onChanged,
}: {
  post: PostDetail;
  onChanged: (next: PostDetail) => void;
}) {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Service[]>([]);
  const [busy, setBusy] = useState<string | null>(null);
  const myCount = post.services.filter(
    (s) => s.attachedBy?.id === wt.me?.id,
  ).length;
  const taken = new Set(post.services.map((s) => s.service.id));

  useEffect(() => {
    const key = q.trim();
    if (!open || !key || !realAuth) return;
    let live = true;
    const t = setTimeout(async () => {
      try {
        const page = await fetchSearchPage(
          {
            q: key,
            filter: { ...FILTER_DEFAULT, use: ["live", "stop"] },
            mobileOnly: false,
            sort: "rel",
          },
          0,
        );
        if (live) setFound(page.direct);
      } catch (e) {
        if (live) wt.toast(failureText("검색하지", toApiError(e)));
      }
    }, 300);
    return () => {
      live = false;
      clearTimeout(t);
    };
    // 검색어가 바뀔 때만 다시 찾는다(wt 는 매 렌더 새로 만들어진다)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [q, open]);

  const attach = (serviceId: string) =>
    wt.requireLogin(async () => {
      setBusy(serviceId);
      try {
        onChanged(await communityApi.attach(post.id, serviceId));
      } catch (e) {
        wt.toast(failureText("서비스를 첨부하지", toApiError(e)));
      } finally {
        setBusy(null);
      }
    }, "로그인한 회원만 서비스를 첨부할 수 있어요.");
  const detach = async (attachmentId: string) => {
    if (!window.confirm("이 첨부를 제거할까요? 서비스 자체는 그대로예요."))
      return;
    try {
      onChanged(await communityApi.detach(post.id, attachmentId));
    } catch (e) {
      wt.toast(failureText("첨부를 제거하지", toApiError(e)));
    }
  };

  return (
    <section aria-labelledby="related-title" className="flex flex-col gap-3">
      <div className="flex items-center gap-2">
        <h2 id="related-title" className="m-0 text-[17px] font-extrabold">
          관련 서비스{" "}
          <span className="font-mono text-14 text-muted">
            {post.services.length}
          </span>
        </h2>
        <Button
          size="sm"
          variant="ghost"
          className="ml-auto"
          onClick={() =>
            wt.requireLogin(
              () => setOpen((v) => !v),
              "로그인한 회원만 서비스를 첨부할 수 있어요.",
            )
          }
        >
          {open ? "닫기" : "서비스 첨부"}
        </Button>
      </div>
      {open && (
        <div className="rounded-md border border-border bg-card p-3">
          <input
            className={inputClass}
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="서비스 이름으로 찾기"
            aria-label="첨부할 서비스 검색"
          />
          <p className="mt-2 mb-0 text-12 text-muted">
            내가 이 글에 붙인 서비스 {myCount}/{ATTACH_PER_MEMBER}개 · 자기
            서비스와 다른 사람의 서비스 모두 붙일 수 있어요.
          </p>
          <ul className="m-0 mt-2 flex list-none flex-col gap-1.5 p-0">
            {found.map((s) => (
              <li
                key={s.id}
                className="flex items-center gap-2 rounded-md border border-border px-3 py-2"
              >
                <span className="min-w-0 flex-1">
                  <b className="block truncate text-14">{s.name}</b>
                  <span className="block truncate text-12 text-muted">
                    {s.tagline}
                  </span>
                </span>
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={
                    busy === s.id ||
                    taken.has(s.id) ||
                    myCount >= ATTACH_PER_MEMBER
                  }
                  onClick={() => attach(s.id)}
                >
                  {taken.has(s.id) ? "첨부됨" : "첨부"}
                </Button>
              </li>
            ))}
          </ul>
        </div>
      )}
      {post.services.length === 0 ? (
        <p className="m-0 text-14 text-muted">
          아직 붙은 서비스가 없어요. 이미 있는 서비스가 있다면 알려 주세요.
        </p>
      ) : (
        <ul className="m-0 grid list-none grid-cols-2 gap-3 p-0 @max-[620px]/app:grid-cols-1">
          {post.services.map((a) => (
            <li
              key={a.attachmentId}
              className="flex flex-col gap-2 rounded-md border border-border bg-card p-3"
            >
              <RouteLink
                to="detail"
                params={{ id: a.service.id }}
                className="flex items-center gap-3 hover:underline"
              >
                <span className="grid size-10 shrink-0 place-items-center overflow-hidden rounded-md border border-ink/6 bg-light text-14 font-bold">
                  {a.service.iconUrl ? (
                    <SafeImg
                      src={a.service.iconUrl}
                      className="size-full object-cover"
                      fallback={a.service.name.slice(0, 1)}
                    />
                  ) : (
                    a.service.name.slice(0, 1)
                  )}
                </span>
                <span className="min-w-0">
                  <b className="block truncate text-14">{a.service.name}</b>
                  <span className="block truncate text-12 text-muted">
                    {a.service.tagline}
                  </span>
                </span>
              </RouteLink>
              <div className="flex items-center gap-1 text-12 text-muted">
                {a.attachedBy && <AuthorChip author={a.attachedBy} size={18} />}
                <span className="ml-auto flex gap-1">
                  {a.canRemove && (
                    <MiniButton onClick={() => void detach(a.attachmentId)}>
                      제거
                    </MiniButton>
                  )}
                  <ReportButton
                    target={{
                      targetType: "POST_SERVICE",
                      targetId: a.attachmentId,
                      label: `첨부된 서비스 ${a.service.name}`,
                    }}
                  />
                </span>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
