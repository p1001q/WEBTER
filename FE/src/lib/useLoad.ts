"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { toApiError, type ApiError } from "@/api/errors";

type LoadState<T> =
  | { status: "loading" }
  | { status: "ready"; data: T }
  | { status: "error"; error: ApiError };

/**
 * 화면이 보여 줄 값을 비동기로 받아 온다. 조건(`key`)이 바뀌면 이전 요청의 결과는 버리고 다시 받는다.
 * `reload()`는 로딩 표시 없이 조용히 다시 받고, `retry()`는 처음부터 다시 받는다.
 */
export function useLoad<T>(
  load: () => Promise<T>,
  key: string,
  /** 서버가 이미 받은 공개 데이터. 있으면 처음부터 이 값으로 그리고(서버 HTML 포함), 뒤이어 조용히 다시 받는다 */
  initial?: T,
) {
  const [state, setState] = useState<LoadState<T> & { key: string }>(
    initial === undefined
      ? { status: "loading", key }
      : { status: "ready", data: initial, key },
  );
  const loadRef = useRef(load);
  useEffect(() => {
    loadRef.current = load;
  });
  const [attempt, setAttempt] = useState(0);
  const [silent, setSilent] = useState(0);
  useEffect(() => {
    let alive = true;
    loadRef.current().then(
      (data) => alive && setState({ status: "ready", data, key }),
      (e) => alive && setState({ status: "error", error: toApiError(e), key }),
    );
    return () => {
      alive = false;
    };
  }, [key, attempt, silent]);
  const current: LoadState<T> =
    state.key === key ? state : { status: "loading" };
  const retry = useCallback(() => {
    setState({ status: "loading", key });
    setAttempt((n) => n + 1);
  }, [key]);
  const reload = useCallback(() => setSilent((n) => n + 1), []);
  return { ...current, retry, reload };
}
