/** 마이페이지 탭 순서(화면 위치 순서. 본문이 들어오는 방향을 정할 때 쓴다) */
export const MYPAGE_TABS = [
  "services",
  "reflections",
  "reviews",
  "comments",
  "posts",
  "opinions",
  "saved",
  "collections",
  "analytics",
  "wallet",
  "settings",
] as const;
export type MyPageTab = (typeof MYPAGE_TABS)[number];
