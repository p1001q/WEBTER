"use client";

import { useEffect, useRef, useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { DISPLAY } from "@/domain/policy";
import { urlFormat } from "@/domain/validation";
import type { UrlSt } from "./serviceFormState";

const delay = (ms: number) => new Promise((r) => setTimeout(r, ms));

/**
 * 서비스 주소의 형식·접속 검사 상태. 주소를 고치면 진행 중이던 검사 결과는 버리고(번호표), 화면을 떠나도 버린다.
 * 수정 화면은 이미 등록된 주소라 검사한 것으로 시작한다.
 */
export function useServiceUrlCheck({
  editing,
  url,
  setUrl,
  check,
}: {
  editing: boolean;
  url: string;
  setUrl: (url: string) => void;
  /** 서버에 접속 가능한지·중복인지 확인한다(수정이면 자기 자신은 제외) */
  check: (url: string) => Promise<UrlSt>;
}) {
  const [urlSt, setUrlSt] = useState<UrlSt>(() =>
    editing
      ? {
          state: "ok",
          msg: "등록된 주소예요. 주소를 바꾸면 다시 검사해야 해요.",
        }
      : { state: "idle" },
  );
  /** 진행 중인 접속 검사 번호. 주소를 고치거나 화면을 떠나면 올려서 이전 결과를 버린다 */
  const run = useRef(0);
  useEffect(
    () => () => {
      run.current = -1;
    },
    [],
  );
  const onUrl = (v: string) => {
    setUrl(v);
    run.current++;
    const fm = urlFormat(v);
    setUrlSt(fm.state === "format" ? fm : { state: "idle" });
  };
  const runCheck = async () => {
    const fm = urlFormat(url);
    if (fm.state !== "pass") {
      setUrlSt(
        fm.state === "idle"
          ? { state: "format", msg: "서비스 주소를 입력해 주세요." }
          : fm,
      );
      return;
    }
    setUrlSt({ state: "checking" });
    const mine = ++run.current;
    let r: UrlSt;
    try {
      [r] = await Promise.all([check(url), delay(DISPLAY.urlCheckDelay)]);
    } catch (e) {
      // 주소 자체가 아니라 확인 요청이 실패한 것이라 접속 불가와 구분해서 다시 검사하게 한다
      r = {
        state: "error",
        msg: failureText("주소를 확인하지", toApiError(e)),
      };
    }
    if (run.current === mine) setUrlSt(r);
  };
  return { urlSt, onUrl, runCheck };
}
