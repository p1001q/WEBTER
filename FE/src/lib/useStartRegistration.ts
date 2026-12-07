"use client";

import { registrationDraftApi } from "@/api/real/registrationDraftApi";
import { useWt } from "@/providers/context";

/**
 * 서비스 등록을 시작한다. 임시 저장한 내용이 있으면 등록 화면으로 이동하기 전에,
 * 지금 보던 화면 위에서 이어서 쓸지 새로 쓸지 먼저 묻는다.
 */
export function useStartRegistration() {
  const wt = useWt();
  return () =>
    wt.requireLogin(async () => {
      if (!wt.me) return;
      try {
        const draft = await registrationDraftApi(wt.me.id).get();
        if (draft) {
          wt.setModal({ type: "registration-draft", draft });
          return;
        }
      } catch {
        // 확인하지 못하면 등록 화면에서 다시 확인한다
      }
      wt.go("register");
    }, "서비스를 등록하려면 로그인이 필요해요.");
}
