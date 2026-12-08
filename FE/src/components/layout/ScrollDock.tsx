"use client";

import { usePathname } from "next/navigation";
import { useEffect } from "react";
import { attachScrollDock } from "@/lib/scrollDock";

/**
 * 메인 탭·인기 기간·필터·보기 방식이 스크롤을 올리면 다시 나타나도록 움직임을 붙인다(화면 없음).
 * 화면을 옮기면 처음 상태로 다시 시작한다.
 */
export function ScrollDock() {
  const path = usePathname();
  useEffect(() => attachScrollDock(), [path]);
  return null;
}
