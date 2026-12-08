"use client";

import type { ReactNode } from "react";
import type { ApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { Skeleton } from "@/components/ui/Skeleton";
import { Nubi } from "@/components/ui/Nubi";
import { Restricted } from "./Restricted";

type State<T> =
  | { status: "loading" }
  | { status: "ready"; data: T }
  | { status: "error"; error: ApiError };

/**
 * `useLoad` 의 결과를 화면으로 바꾼다. 받는 중에는 자리 표시, 대상이 없거나 볼 수 없으면 안내 화면,
 * 그 밖의 오류는 다시 시도 버튼을 보여 준다.
 */
export function LoadView<T>({
  state,
  retry,
  notFoundTitle = "찾을 수 없어요",
  notFoundDesc = "삭제되었거나 볼 수 없는 페이지예요. 주소를 다시 확인해 주세요.",
  skeleton,
  children,
}: {
  state: State<T>;
  retry: () => void;
  notFoundTitle?: string;
  notFoundDesc?: string;
  skeleton?: ReactNode;
  children: (data: T) => ReactNode;
}) {
  if (state.status === "loading")
    return (
      <div className="page-wrap pt-8" aria-busy="true">
        {skeleton ?? (
          <div className="flex flex-col gap-3">
            <Skeleton className="h-8 w-1/3" />
            <Skeleton className="h-24 w-full" />
            <Skeleton className="h-24 w-full" />
          </div>
        )}
      </div>
    );
  if (state.status === "error") {
    const kind = state.error.kind;
    if (kind === "notFound" || kind === "forbidden")
      return (
        <Restricted
          title={notFoundTitle}
          desc={notFoundDesc}
          variant={kind === "notFound" ? "notFound" : "restricted"}
        />
      );
    return (
      <div className="page-wrap">
        <div
          className="flex flex-col items-center gap-3 py-10 text-center"
          role="alert"
        >
          <Nubi variant="error" />
          <p className="mb-4 text-text-2">{state.error.message}</p>
          <Button variant="ghost" onClick={retry}>
            다시 시도
          </Button>
        </div>
      </div>
    );
  }
  return <>{children(state.data)}</>;
}
