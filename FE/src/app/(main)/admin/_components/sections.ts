/** 운영진 화면의 메뉴. 대시보드의 건수를 눌러 해당 목록으로 이동할 때도 이 값을 쓴다. */
export const SECTIONS = {
  dashboard: "대시보드",
  members: "회원 관리",
  services: "서비스 관리",
  teams: "팀 관리",
  collections: "컬렉션 관리",
  reports: "통합 신고",
  community: "소통터 관리",
  inquiries: "건의·문의",
  campaigns: "홍보 캠페인",
  wallet: "웹전·하입",
  taxonomy: "카테고리·태그",
  ai: "AI·진단",
  notices: "공지사항",
  history: "조치 이력",
} as const;

export type Section = keyof typeof SECTIONS;

/** 이동하면서 목록에 미리 적용할 조건(상태 필터 등) */
export type Preset = Record<string, string>;

export type Go = (section: Section, preset?: Preset) => void;

export interface SectionProps {
  preset: Preset;
  go: Go;
}
