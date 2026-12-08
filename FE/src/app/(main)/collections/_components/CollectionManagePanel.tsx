"use client";

import { useState, type DragEvent } from "react";
import { collectionApi } from "@/api/collections";
import type {
  CollectionDetail,
  CollectionItem,
  CollectionNode,
} from "@/api/collectionTypes";
import { failureText, toApiError } from "@/api/errors";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { selectClass } from "@/components/ui/field";
import {
  addNodeBlock,
  COLLECTION_LIMITS,
  flattenItems,
  moveNodeBlock,
  neighborSlot,
  nodeIdOfItem,
} from "@/domain/collectionTree";
import { useWtUi } from "@/providers/context";
import { AddServicePanel } from "./AddServicePanel";
import { NamePrompt } from "./NamePrompt";

/** 트리의 모든 분류를 (이름, id, 깊이) 목록으로 편다. 이동 목적지 선택에 쓴다 */
function listNodes(n: CollectionNode): CollectionNode[] {
  return [n, ...n.children.flatMap(listNodes)];
}
const indent = (depth: number) => "· ".repeat(depth - 1);

/**
 * 관리 권한자의 도구: 한도 안내, 공개 전환, 서비스 추가, 분류 만들기와 이동·삭제, 서비스 정렬.
 * 정렬은 끌어 놓기와 같은 일을 하는 위/아래·분류 이동 버튼을 항상 함께 제공한다(키보드·보조 기기 대체).
 */
export function CollectionManagePanel({
  c,
  reload,
  onDelete,
}: {
  c: CollectionDetail;
  reload: () => void;
  onDelete: () => void;
}) {
  const wt = useWtUi();
  const m = c.manage!;
  const [adding, setAdding] = useState(false);
  const [busy, setBusy] = useState(false);
  const [pendingNode, setPendingNode] = useState<{
    node: CollectionNode;
    serviceCount: number;
    descendantNodeCount: number;
  } | null>(null);
  const [drag, setDrag] = useState<string | null>(null);
  const [prompt, setPrompt] = useState<{
    title: string;
    initial: string;
    submit: (name: string) => Promise<unknown>;
  } | null>(null);
  const flat = flattenItems(c.tree);
  const taken = new Set(flat.flatMap((i) => (i.service ? [i.service.id] : [])));
  const nodes = listNodes(c.tree);
  const hiddenCount = flat.filter((i) => i.hidden).length;

  const run = async (
    what: string,
    fn: () => Promise<unknown>,
    done?: string,
  ) => {
    setBusy(true);
    try {
      await fn();
      if (done) wt.toast(done);
      reload();
      return true;
    } catch (e) {
      wt.toast(failureText(what, toApiError(e)), { err: true });
      return false;
    } finally {
      setBusy(false);
    }
  };
  const addNode = (parentId: string | null) => {
    const block = addNodeBlock(c.tree, parentId);
    if (block) return wt.toast(block, { err: true });
    setPrompt({
      title: "분류 만들기",
      initial: "",
      submit: (name) =>
        run("분류를 만들지", () =>
          collectionApi.addNode(c.id, { parentId, name }),
        ),
    });
  };
  const renameNode = (n: CollectionNode) =>
    setPrompt({
      title: "분류 이름 변경",
      initial: n.name ?? "",
      submit: (name) =>
        run("분류 이름을 바꾸지", () =>
          collectionApi.renameNode(c.id, n.id!, name),
        ),
    });
  const askRemoveNode = async (n: CollectionNode) => {
    try {
      const impact = await collectionApi.nodeImpact(c.id, n.id!);
      setPendingNode({ node: n, ...impact });
    } catch (e) {
      wt.toast(failureText("삭제 영향을 확인하지", toApiError(e)), {
        err: true,
      });
    }
  };
  const moveItemTo = (
    item: CollectionItem,
    nodeId: string | null,
    index: number,
  ) =>
    run("서비스를 옮기지", () =>
      collectionApi.moveItem(c.id, item.itemId, { nodeId, index }),
    );

  const onDropOn = (e: DragEvent, nodeId: string | null, index: number) => {
    e.preventDefault();
    e.stopPropagation();
    const id = drag ?? e.dataTransfer.getData("text/plain");
    setDrag(null);
    const item = flat.find((i) => i.itemId === id);
    if (item) void moveItemTo(item, nodeId, index);
  };

  const renderItem = (
    item: CollectionItem,
    node: CollectionNode,
    i: number,
  ) => {
    const slotUp = neighborSlot(c.tree, item.itemId, -1);
    const slotDown = neighborSlot(c.tree, item.itemId, 1);
    const name = item.service?.name ?? "비공개된 서비스";
    return (
      <li
        key={item.itemId}
        draggable={!busy}
        onDragStart={(e) => {
          setDrag(item.itemId);
          e.dataTransfer.setData("text/plain", item.itemId);
          e.dataTransfer.effectAllowed = "move";
        }}
        onDragEnd={() => setDrag(null)}
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => onDropOn(e, node.id, i)}
        className="flex flex-wrap items-center gap-2 rounded-lg border border-border bg-card px-3 py-2"
        data-component="collection-item"
      >
        <span
          className="cursor-grab text-muted"
          aria-hidden
          title="끌어서 옮기기"
        >
          <Icon name="menu" size={16} />
        </span>
        <span className="min-w-0 flex-1">
          {item.service ? (
            <RouteLink
              to="detail"
              params={{ id: item.service.id }}
              className="font-bold hover:underline"
            >
              {name}
            </RouteLink>
          ) : (
            <b className="text-muted">{name}</b>
          )}
          {item.hidden && (
            <span className="ml-2 text-12 text-muted">
              공개 화면에서는 숨겨져요(다시 공개되면 이 자리로 돌아와요)
            </span>
          )}
        </span>
        <Button
          size="sm"
          variant="ghost"
          disabled={busy || !slotUp}
          aria-label={`${name} 위로`}
          onClick={() =>
            slotUp && void moveItemTo(item, slotUp.nodeId, slotUp.index)
          }
        >
          ↑
        </Button>
        <Button
          size="sm"
          variant="ghost"
          disabled={busy || !slotDown}
          aria-label={`${name} 아래로`}
          onClick={() =>
            slotDown && void moveItemTo(item, slotDown.nodeId, slotDown.index)
          }
        >
          ↓
        </Button>
        <select
          className={`${selectClass} h-8! w-[150px]! text-13`}
          aria-label={`${name} 분류 이동`}
          value={nodeIdOfItem(c.tree, item.itemId) ?? ""}
          disabled={busy}
          onChange={(e) => {
            const to = e.target.value || null;
            const dest = nodes.find((n) => n.id === to);
            void moveItemTo(item, to, dest ? dest.items.length : 0);
          }}
        >
          {nodes.map((n) => (
            <option key={n.id ?? "root"} value={n.id ?? ""}>
              {indent(n.depth)}
              {n.name ?? "컬렉션 바로 아래"}
            </option>
          ))}
        </select>
        <Button
          size="sm"
          variant="ghost"
          disabled={busy}
          aria-label={`${name} 빼기`}
          onClick={() =>
            void run(
              "서비스를 빼지",
              () => collectionApi.removeItem(c.id, item.itemId),
              "컬렉션에서 뺐어요.",
            )
          }
        >
          빼기
        </Button>
      </li>
    );
  };

  const renderNode = (node: CollectionNode) => (
    <div
      key={node.id ?? "root"}
      className={node.id ? "mt-5 border-l-2 border-border pl-4" : ""}
      onDragOver={(e) => e.preventDefault()}
      onDrop={(e) => onDropOn(e, node.id, node.items.length)}
      data-component="collection-node"
    >
      <div className="mb-2 flex flex-wrap items-center gap-2">
        <h3
          className={`m-0 font-extrabold ${node.id ? "text-17" : "text-16 text-muted"}`}
        >
          {node.name ?? "컬렉션 바로 아래"}
        </h3>
        {node.id && (
          <>
            <Button
              size="sm"
              variant="text"
              disabled={busy}
              onClick={() => renameNode(node)}
            >
              이름 변경
            </Button>
            <select
              className={`${selectClass} h-8! w-[170px]! text-13`}
              aria-label={`${node.name} 분류 이동`}
              value={
                nodes.find((n) => n.children.some((x) => x.id === node.id))
                  ?.id ?? ""
              }
              disabled={busy}
              onChange={(e) => {
                const to = e.target.value || null;
                const block = moveNodeBlock(c.tree, node.id!, to);
                if (block) return wt.toast(block, { err: true });
                void run("분류를 옮기지", () =>
                  collectionApi.moveNode(c.id, node.id!, {
                    parentId: to,
                    index: 0,
                  }),
                );
              }}
            >
              {nodes
                .filter((n) => n.id !== node.id)
                .map((n) => (
                  <option key={n.id ?? "root"} value={n.id ?? ""}>
                    {indent(n.depth)}
                    {n.name ?? "컬렉션 바로 아래"}
                  </option>
                ))}
            </select>
            <Button
              size="sm"
              variant="text"
              disabled={busy}
              onClick={() => void askRemoveNode(node)}
            >
              삭제
            </Button>
          </>
        )}
        {node.depth < COLLECTION_LIMITS.maxDepth && (
          <Button
            size="sm"
            variant="text"
            disabled={busy}
            onClick={() => addNode(node.id)}
          >
            하위 분류 추가
          </Button>
        )}
      </div>
      {node.items.length > 0 ? (
        <ul className="m-0 flex list-none flex-col gap-2 p-0">
          {node.items.map((it, i) => renderItem(it, node, i))}
        </ul>
      ) : (
        <p className="m-0 mb-1 text-13 text-muted">
          서비스를 이곳으로 끌어 놓거나 위 「서비스 담기」로 추가하세요.
        </p>
      )}
      {node.children.map(renderNode)}
    </div>
  );

  return (
    <section className="mt-6 flex flex-col gap-4" aria-label="컬렉션 관리">
      <Note>
        서비스 {m.totalItemCount}/{m.itemLimit}개(숨겨진 서비스 포함) · 분류{" "}
        {m.nodeCount}/{m.nodeLimit}개 · 분류는 컬렉션 아래 {m.maxDepth - 1}
        단계까지. 공개 화면에서는 비공개·운영 숨김 서비스가 보이지 않아요
        {hiddenCount > 0 ? ` (지금 ${hiddenCount}개)` : ""}.
      </Note>
      <div className="flex flex-wrap gap-2">
        <Button
          size="sm"
          onClick={() => setAdding((v) => !v)}
          aria-expanded={adding}
        >
          서비스 담기
        </Button>
        <Button
          size="sm"
          variant="ghost"
          disabled={busy}
          onClick={() => addNode(null)}
        >
          분류 만들기
        </Button>
        {m.canEditVisibility && (
          <Button
            size="sm"
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run(
                "공개 상태를 바꾸지",
                () =>
                  collectionApi.setVisibility(
                    c.id,
                    c.visibility === "PUBLIC" ? "PRIVATE" : "PUBLIC",
                  ),
                c.visibility === "PUBLIC"
                  ? "비공개로 바꿨어요."
                  : "공개로 바꿨어요.",
              )
            }
          >
            {c.visibility === "PUBLIC" ? "비공개로 전환" : "공개로 전환"}
          </Button>
        )}
        <Button size="sm" variant="ghost" disabled={busy} onClick={onDelete}>
          컬렉션 삭제
        </Button>
      </div>
      {adding && (
        <AddServicePanel
          taken={taken}
          onAdd={(serviceId) =>
            run(
              "서비스를 담지",
              () => collectionApi.addItem(c.id, { serviceId, nodeId: null }),
              "서비스를 담았어요.",
            )
          }
        />
      )}
      <div>{renderNode(c.tree)}</div>
      {prompt && (
        <NamePrompt
          title={prompt.title}
          initial={prompt.initial}
          onClose={() => setPrompt(null)}
          onSubmit={prompt.submit}
        />
      )}
      {pendingNode && (
        <ConfirmDeleteModal
          title="분류를 삭제할까요?"
          body={`‘${pendingNode.node.name}’ 분류와 하위 분류 ${pendingNode.descendantNodeCount}개, 담긴 서비스 연결 ${pendingNode.serviceCount}개가 삭제돼요. 원래 서비스는 그대로 남아요.`}
          confirm="분류 삭제"
          onClose={() => setPendingNode(null)}
          onConfirm={() =>
            run(
              "분류를 삭제하지",
              () => collectionApi.removeNode(c.id, pendingNode.node.id!),
              "분류를 삭제했어요.",
            )
          }
        />
      )}
    </section>
  );
}
