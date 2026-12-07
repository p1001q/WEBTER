"use client";

import { useState, type ReactNode } from "react";
import { failureText, toApiError } from "@/api/errors";
import { folderApi } from "@/api/folders";
import {
  FOLDER_LIMITS,
  type Folder,
  type FolderItem,
  type FolderScope,
  type FolderSort,
} from "@/api/folderTypes";
import { ServiceRow } from "@/components/service/ServiceRow";
import {
  rowClass,
  rowDescClass,
  rowMainClass,
  rowTitleClass,
} from "@/components/service/rowStyles";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Icon } from "@/components/ui/Icon";
import { MiniButton } from "@/components/ui/MiniButton";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { scoreAll } from "@/domain/score";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { cx } from "@/lib/cx";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import {
  FolderAssignModal,
  FolderCopyModal,
  FolderDeleteModal,
  FolderMoveModal,
  FolderNameModal,
} from "./FolderModals";
import { findFolder, parentIdOf, siblingsOf } from "./folderTree";

type Modal =
  | { type: "create"; parentId: string | null }
  | { type: "rename"; folder: Folder }
  | { type: "move"; folder: Folder }
  | { type: "delete"; folder: Folder }
  | { type: "copy"; folder: Folder }
  | { type: "assign"; item: FolderItem };

const scopeKey = (s: FolderScope) =>
  s.type === "FOLDER" ? `F${s.id}` : s.type;

/**
 * 저장한 서비스의 폴더 관리(정책 P1-Q036~050)와 폴더→컬렉션 복사. 폴더는 본인만 보며 서비스 저장과 별개로 분류만 한다.
 * 전체·미분류는 시스템 목록이다. 서버 연결이 없는 환경에서는 쓰지 않는다.
 */
/** 화면 정렬: 서버 정렬 3가지에 화면에서 계산하는 인기순을 더한다 */
type ViewSort = FolderSort | "POPULAR";

export function SavedFoldersPanel() {
  const wt = useWt();
  const api = folderApi!;
  const [version, setVersion] = useState(0);
  const [scope, setScope] = useState<FolderScope>({ type: "ALL" });
  const [sort, setSort] = useState<ViewSort>("LATEST");
  const [modal, setModal] = useState<Modal | null>(null);
  // 저장 해제가 일어나면(다른 화면 포함) 수와 목록을 다시 받는다
  const stamp = `${version}:${wt.saves.size}`;
  const overview = useLoad(() => api.overview(), `ov:${stamp}`);
  // 인기순은 서버가 아니라 화면에서 서비스 점수로 정렬한다(서버에는 최신순으로 받는다)
  const apiSort: FolderSort = sort === "POPULAR" ? "LATEST" : sort;
  const items = useLoad(
    () => api.items(scope, apiSort),
    `it:${scopeKey(scope)}:${apiSort}:${stamp}`,
  );
  const reload = () => setVersion((v) => v + 1);

  const folders = overview.status === "ready" ? overview.data.folders : [];
  const selected =
    scope.type === "FOLDER" && overview.status === "ready"
      ? findFolder(folders, scope.id)
      : null;
  // 삭제·이동으로 선택한 폴더가 사라지면 전체로 돌아간다
  if (scope.type === "FOLDER" && overview.status === "ready" && !selected) {
    setScope({ type: "ALL" });
    setSort("LATEST");
  }
  const choose = (s: FolderScope) => {
    setScope(s);
    setSort(s.type === "FOLDER" ? "MANUAL" : "LATEST");
  };

  const act = async (what: string, run: () => Promise<unknown>) => {
    try {
      await run();
      reload();
    } catch (e) {
      const ae = toApiError(e);
      wt.toast(ae.kind === "rule" ? ae.message : failureText(what, ae), {
        err: true,
      });
    }
  };

  const ov = overview.status === "ready" ? overview.data : null;
  const siblings = selected ? siblingsOf(folders, selected.id) : null;
  const index =
    siblings && selected ? siblings.findIndex((f) => f.id === selected.id) : -1;

  const renderFolder = (f: Folder): ReactNode => (
    <li key={f.id}>
      <button
        type="button"
        onClick={() => choose({ type: "FOLDER", id: f.id })}
        aria-current={scope.type === "FOLDER" && scope.id === f.id}
        className={cx(
          "flex w-full items-center gap-1.5 rounded-sm py-1.5 pr-2 text-left text-14 hover:bg-light",
          scope.type === "FOLDER" && scope.id === f.id && "bg-light font-bold",
        )}
        style={{ paddingLeft: 8 + (f.depth - 1) * 16 }}
      >
        <Icon name="list" size={14} />
        <span className="min-w-0 flex-1 truncate">{f.name}</span>
        <span className="text-12 text-muted">{f.serviceCount}</span>
      </button>
      {f.children.length > 0 && (
        <ul className="m-0 list-none p-0">{f.children.map(renderFolder)}</ul>
      )}
    </li>
  );

  const sysButton = (
    label: string,
    count: number | undefined,
    s: FolderScope,
  ) => (
    <button
      type="button"
      onClick={() => choose(s)}
      aria-current={scope.type === s.type}
      className={cx(
        "flex w-full items-center gap-1.5 rounded-sm px-2 py-1.5 text-left text-14 hover:bg-light",
        scope.type === s.type && "bg-light font-bold",
      )}
    >
      <Icon name="bookmark" size={14} />
      <span className="min-w-0 flex-1 truncate">{label}</span>
      <span className="text-12 text-muted">{count ?? ""}</span>
    </button>
  );

  const move = (item: FolderItem, at: number, delta: number) =>
    scope.type === "FOLDER" &&
    act("순서를 바꾸지", () =>
      api.moveItem(scope.id, item.serviceId, at + delta),
    );

  return (
    <div className="grid grid-cols-[240px_minmax(0,1fr)] gap-6 pt-2 @max-[760px]/app:grid-cols-1">
      <aside aria-label="저장 폴더" className="flex flex-col gap-2">
        <div className="flex items-center justify-between">
          <b className="text-14">폴더</b>
          <MiniButton
            onClick={() =>
              setModal({
                type: "create",
                parentId:
                  selected && selected.depth < FOLDER_LIMITS.depth
                    ? selected.id
                    : null,
              })
            }
            disabled={!!ov && ov.folderCount >= ov.folderLimit}
          >
            <Icon name="plus" size={13} />
            {selected && selected.depth < FOLDER_LIMITS.depth
              ? "하위 폴더"
              : "새 폴더"}
          </MiniButton>
        </div>
        <ul className="m-0 list-none p-0">
          <li>{sysButton("전체", ov?.totalSaved, { type: "ALL" })}</li>
          <li>
            {sysButton("미분류", ov?.unclassified, { type: "UNCLASSIFIED" })}
          </li>
          {folders.map(renderFolder)}
        </ul>
        {ov && (
          <p className="m-0 text-12 text-muted">
            폴더 {ov.folderCount}/{ov.folderLimit}개 · 최대 {ov.maxDepth}단계 ·
            나만 볼 수 있어요
          </p>
        )}
        {overview.status === "error" && (
          <Note tone="wine" role="alert">
            폴더를 불러오지 못했어요.
            <MiniButton onClick={overview.retry}>다시 시도</MiniButton>
          </Note>
        )}
      </aside>

      <section className="min-w-0">
        <div className="mb-3 flex flex-wrap items-center gap-2">
          <b className="mr-auto min-w-0 truncate text-16">
            {selected
              ? selected.name
              : scope.type === "UNCLASSIFIED"
                ? "미분류"
                : "전체"}
          </b>
          <SegmentedControl<ViewSort>
            label="정렬"
            value={sort}
            onChange={setSort}
            options={[
              ...(selected ? ([["MANUAL", "직접 정한 순서"]] as const) : []),
              ["LATEST", "최신순"],
              ["OLDEST", "과거순"],
              ["POPULAR", "인기순"],
            ]}
          />
          {selected && (
            <>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => setModal({ type: "copy", folder: selected })}
              >
                컬렉션으로 복사
              </Button>
              <MiniButton
                onClick={() => setModal({ type: "rename", folder: selected })}
              >
                이름 변경
              </MiniButton>
              <MiniButton
                onClick={() => setModal({ type: "move", folder: selected })}
              >
                이동
              </MiniButton>
              <MiniButton
                disabled={index <= 0}
                aria-label="폴더를 위로"
                onClick={() =>
                  act("순서를 바꾸지", () =>
                    api.move(selected.id, {
                      parentId: parentIdOf(folders, selected.id) ?? null,
                      index: index - 1,
                    }),
                  )
                }
              >
                위로
              </MiniButton>
              <MiniButton
                disabled={!siblings || index >= siblings.length - 1}
                aria-label="폴더를 아래로"
                onClick={() =>
                  act("순서를 바꾸지", () =>
                    api.move(selected.id, {
                      parentId: parentIdOf(folders, selected.id) ?? null,
                      index: index + 1,
                    }),
                  )
                }
              >
                아래로
              </MiniButton>
              <MiniButton
                onClick={() => setModal({ type: "delete", folder: selected })}
              >
                <Icon name="trash" size={13} />
                삭제
              </MiniButton>
            </>
          )}
        </div>

        {items.status === "loading" && <ServiceListSkeleton view="list" />}
        {items.status === "error" && (
          <Note tone="wine" role="alert">
            저장한 서비스를 불러오지 못했어요.
            <MiniButton onClick={items.retry}>다시 시도</MiniButton>
          </Note>
        )}
        {items.status === "ready" &&
          (items.data.length ? (
            <ul className="m-0 list-none p-0">
              {(sort === "POPULAR"
                ? [...items.data].sort((a, b) => {
                    const sa = wt.svc(a.serviceId);
                    const sb = wt.svc(b.serviceId);
                    return (sb ? scoreAll(sb) : -1) - (sa ? scoreAll(sa) : -1);
                  })
                : items.data
              ).map((item, i) => {
                const s = wt.svc(item.serviceId);
                const names = item.folderIds
                  .map((id) => findFolder(folders, id)?.name)
                  .filter(Boolean);
                return (
                  <li key={item.serviceId} className="border-b border-border">
                    {s && s.pub === "public" ? (
                      <ServiceRow s={s} confirmUnsave />
                    ) : (
                      <div
                        className={rowClass}
                        data-saved-hidden={item.serviceId}
                      >
                        <div className={rowMainClass}>
                          <div className={cx(rowTitleClass, "text-muted")}>
                            <span className="truncate">{item.name}</span>
                          </div>
                          <div className={rowDescClass}>
                            지금은 볼 수 없는 서비스예요
                          </div>
                        </div>
                        <MiniButton
                          onClick={() =>
                            act("저장을 해제하지", () =>
                              wt.toggleSave(item.serviceId),
                            )
                          }
                        >
                          <Icon name="bookmark" size={13} />
                          저장 해제
                        </MiniButton>
                      </div>
                    )}
                    <div className="flex flex-wrap items-center gap-x-2 gap-y-1 pb-2 pl-1 text-12 text-muted">
                      {names.length ? (
                        names.map((n) => (
                          <span
                            key={n}
                            className="rounded-pill bg-light px-2 py-0.5"
                          >
                            {n}
                          </span>
                        ))
                      ) : (
                        <span>미분류</span>
                      )}
                      <MiniButton
                        onClick={() => setModal({ type: "assign", item })}
                      >
                        <Icon name="list" size={13} />
                        폴더 지정
                      </MiniButton>
                      {selected && (
                        <>
                          <MiniButton
                            disabled={sort !== "MANUAL" || i === 0}
                            onClick={() => move(item, i, -1)}
                          >
                            위로
                          </MiniButton>
                          <MiniButton
                            disabled={
                              sort !== "MANUAL" || i === items.data.length - 1
                            }
                            onClick={() => move(item, i, 1)}
                          >
                            아래로
                          </MiniButton>
                          <MiniButton
                            onClick={() =>
                              act("폴더에서 빼지", () =>
                                api.removeItem(selected.id, item.serviceId),
                              )
                            }
                          >
                            폴더에서 빼기
                          </MiniButton>
                        </>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          ) : (
            <EmptyState
              nubi="restricted"
              title={
                scope.type === "FOLDER"
                  ? "이 폴더에 담은 서비스가 없어요"
                  : scope.type === "UNCLASSIFIED"
                    ? "미분류 서비스가 없어요"
                    : "저장한 서비스가 없어요"
              }
              desc={
                scope.type === "FOLDER"
                  ? "전체 목록에서 서비스의 ‘폴더 지정’을 눌러 담아 보세요."
                  : "마음에 드는 서비스를 저장해 두고 나중에 이용해 보세요."
              }
              icon="bookmark"
            />
          ))}
      </section>

      {modal?.type === "create" && (
        <FolderNameModal
          title={modal.parentId ? "하위 폴더 만들기" : "새 폴더"}
          initial=""
          onSubmit={async (name) => {
            await api.create({ parentId: modal.parentId, name });
            reload();
          }}
          onClose={() => setModal(null)}
        />
      )}
      {modal?.type === "rename" && (
        <FolderNameModal
          title="폴더 이름 변경"
          initial={modal.folder.name}
          onSubmit={async (name) => {
            await api.rename(modal.folder.id, name);
            reload();
          }}
          onClose={() => setModal(null)}
        />
      )}
      {modal?.type === "move" && (
        <FolderMoveModal
          folder={modal.folder}
          folders={folders}
          onMove={async (parentId) => {
            await api.move(modal.folder.id, { parentId, index: 9999 });
            reload();
          }}
          onClose={() => setModal(null)}
        />
      )}
      {modal?.type === "delete" && (
        <FolderDeleteModal
          folder={modal.folder}
          onDelete={async () => {
            await api.remove(modal.folder.id);
            reload();
          }}
          onClose={() => setModal(null)}
        />
      )}
      {modal?.type === "assign" && (
        <FolderAssignModal
          item={modal.item}
          folders={folders}
          onAssign={async (ids) => {
            await api.assign(modal.item.serviceId, ids);
            reload();
          }}
          onClose={() => setModal(null)}
        />
      )}
      {modal?.type === "copy" && (
        <FolderCopyModal
          folder={modal.folder}
          onClose={() => setModal(null)}
          onCopied={(id) => {
            wt.toast("폴더를 컬렉션으로 복사했어요.");
            wt.go("collection", { id });
          }}
        />
      )}
    </div>
  );
}
