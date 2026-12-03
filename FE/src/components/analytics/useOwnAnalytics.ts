"use client";

import { useCallback, useEffect, useRef } from "react";
import { OWN_ANALYTICS_ENABLED, ownAnalytics, ownTrack } from "./OwnAnalytics";
import type { OwnTargetType } from "@/lib/ownAnalytics";
import { readCampaignRef } from "@/domain/shareTarget";

const SHARE_REF: Record<string, "link" | "qr" | "native_share"> = {
  share: "link",
  qr: "qr",
  native_share: "native_share",
};

/**
 * 상세 화면 하나의 방문을 기록한다: 조회(모음터·프로필·팀), 공유 주소로 들어온 방문(ref), 활성 화면 표시 시간.
 * 서비스 상세 조회는 공식 VIEW 가 따로 있어 여기서 중복 기록하지 않는다.
 * 표시 시간은 탭이 보이는 동안만 더하고 숨겨지거나 화면을 떠날 때 한 번 기록한다(최대 30분, 1초 미만은 버림).
 */
export function useOwnPageview(
  targetType: OwnTargetType,
  targetId: string | null,
) {
  useEffect(() => {
    if (!OWN_ANALYTICS_ENABLED || !targetId) return;
    if (targetType === "COLLECTION")
      ownTrack({ type: "collection_viewed", targetType, targetId });
    else if (targetType === "PROFILE" || targetType === "TEAM")
      ownTrack({ type: "profile_viewed", targetType, targetId });
    const ref = new URLSearchParams(window.location.search).get("ref");
    // 캠페인 주소로 들어왔으면 캠페인 ID·경로를 함께 보낸다(서버가 활성·종료·대상 일치를 검증해 귀속 여부를 정한다)
    const campaign = readCampaignRef(window.location.search);
    if (ref && ref in SHARE_REF)
      ownTrack({
        type: "shared_content_viewed",
        targetType,
        targetId,
        shareMethod: SHARE_REF[ref],
        ...(campaign
          ? { campaignId: campaign.id, campaignPath: campaign.path }
          : {}),
      });
    let visibleSince: number | null =
      document.visibilityState === "visible" ? Date.now() : null;
    let total = 0;
    const pause = () => {
      if (visibleSince !== null) {
        total += Date.now() - visibleSince;
        visibleSince = null;
      }
    };
    // 누적한 표시 시간을 한 번 기록하고 비운다(같은 시간을 두 번 세지 않는다)
    const record = () => {
      pause();
      const ms = Math.min(Math.round(total), 30 * 60 * 1000);
      total = 0;
      if (ms >= 1000)
        ownTrack({
          type: "active_display_time_recorded",
          targetType,
          targetId,
          durationMs: ms,
        });
    };
    // 탭을 닫거나 새로고침해도 정리가 실행되지 않으므로 숨겨질 때마다 기록한다
    const onVisibility = () => {
      if (document.visibilityState === "visible") visibleSince = Date.now();
      else {
        record();
        // 5초 타이머를 기다리지 않고 방금 기록한 표시 시간까지 바로 보낸다
        void ownAnalytics().flush();
      }
    };
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      document.removeEventListener("visibilitychange", onVisibility);
      record();
    };
  }, [targetType, targetId]);
}

/** 서비스 카드가 50% 이상 1초 넘게 실제로 보이면 노출 1회(같은 카드는 이 화면에서 한 번만). */
export function useOwnImpressionRef(serviceId: string, disabled = false) {
  const observer = useRef<IntersectionObserver | null>(null);
  const timer = useRef<number | null>(null);
  const done = useRef(false);
  const clear = () => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = null;
  };
  useEffect(
    () => () => {
      observer.current?.disconnect();
      clear();
    },
    [],
  );
  return useCallback(
    (node: Element | null) => {
      observer.current?.disconnect();
      clear();
      if (
        !node ||
        disabled ||
        done.current ||
        !OWN_ANALYTICS_ENABLED ||
        typeof IntersectionObserver === "undefined"
      )
        return;
      observer.current = new IntersectionObserver(
        ([entry]) => {
          if (entry.isIntersecting && entry.intersectionRatio >= 0.5) {
            if (timer.current === null)
              timer.current = window.setTimeout(() => {
                if (document.visibilityState === "visible" && !done.current) {
                  done.current = true;
                  ownTrack({
                    type: "service_impression",
                    targetType: "SERVICE",
                    targetId: serviceId,
                  });
                  observer.current?.disconnect();
                }
                timer.current = null;
              }, 1000);
          } else clear();
        },
        { threshold: [0, 0.5] },
      );
      observer.current.observe(node);
    },
    [serviceId, disabled],
  );
}
