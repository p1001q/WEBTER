export const MYPAGE_TABS = [
  "services",
  "saved",
  "collections",
  "reflections",
  "reviews",
  "comments",
  "analytics",
  "settings",
] as const;
export type MyPageTab = (typeof MYPAGE_TABS)[number];
