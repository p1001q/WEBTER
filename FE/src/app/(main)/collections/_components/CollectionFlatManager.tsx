"use client";
import { useState } from "react";
import type { CollectionDetail } from "@/api/collectionTypes";
import { collectionApi } from "@/api/collections";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { flattenItems } from "@/domain/collectionTree";
import { useWtUi } from "@/providers/context";
import { AddServicePanel } from "./AddServicePanel";
export function CollectionFlatManager({
  c,
  reload,
  onDelete,
}: {
  c: CollectionDetail;
  reload: () => void;
  onDelete: () => void;
}) {
  const wt = useWtUi();
  const [adding, setAdding] = useState(false);
  const [busy, setBusy] = useState(false);
  const items = flattenItems(c.tree);
  const taken = new Set(
    items.flatMap((i) => (i.service ? [i.service.id] : [])),
  );
  const run = async (fn: () => Promise<unknown>) => {
    if (busy) return false;
    setBusy(true);
    try {
      await fn();
      reload();
      return true;
    } catch (e) {
      wt.toast(failureText("변경하지", toApiError(e)), { err: true });
      return false;
    } finally {
      setBusy(false);
    }
  };
  return (
    <section
      className="my-6 flex flex-col gap-4 rounded-lg border border-border bg-card p-4"
      aria-label="컬렉션 관리"
    >
      <div className="flex flex-wrap items-center gap-2">
        <b className="mr-auto">
          서비스 {items.length}/{c.manage!.itemLimit}개
        </b>
        <Button size="sm" onClick={() => setAdding((v) => !v)}>
          서비스 담기
        </Button>
        {c.manage!.canEditVisibility && (
          <Button
            size="sm"
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run(() =>
                collectionApi.setVisibility(
                  c.id,
                  c.visibility === "PUBLIC" ? "PRIVATE" : "PUBLIC",
                ),
              )
            }
          >
            {c.visibility === "PUBLIC" ? "비공개로 전환" : "공개로 전환"}
          </Button>
        )}
        <Button size="sm" variant="ghost" onClick={onDelete}>
          컬렉션 삭제
        </Button>
      </div>
      {adding && (
        <AddServicePanel
          taken={taken}
          onAdd={(id) =>
            run(() =>
              collectionApi.addItem(c.id, { serviceId: id, nodeId: null }),
            )
          }
        />
      )}
      <ul className="m-0 list-none divide-y divide-border p-0">
        {items.map((i) => (
          <li key={i.itemId} className="flex items-center gap-3 py-3">
            <span className="min-w-0 flex-1 truncate">
              {i.service?.name ?? "비공개된 서비스"}
            </span>
            <Button
              size="sm"
              variant="ghost"
              disabled={busy}
              onClick={() =>
                void run(() => collectionApi.removeItem(c.id, i.itemId))
              }
            >
              담기 해제
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}
