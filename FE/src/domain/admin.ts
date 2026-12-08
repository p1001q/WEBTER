/** 운영진 화면의 표시 규칙(라벨·조회 조건·이력 전후 상태 해석). 화면과 시험이 같은 값을 쓴다. */

export const DASHBOARD_RANGES = [
  { value: "today", label: "오늘" },
  { value: "7d", label: "최근 7일" },
  { value: "30d", label: "30일" },
  { value: "90d", label: "90일" },
] as const;
export type DashboardRange = (typeof DASHBOARD_RANGES)[number]["value"];

export const REPORT_STATUS_LABEL = {
  WAITING: "대기",
  REVIEWING: "검토 중",
  DONE: "처리 완료",
} as const;
export type ReportQueueStatus = keyof typeof REPORT_STATUS_LABEL;
export type ReportStatusFilter = ReportQueueStatus | "ACTIVE" | "ALL";

export const REPORT_FILTER_OPTIONS: {
  value: ReportStatusFilter;
  label: string;
}[] = [
  { value: "ACTIVE", label: "대기 + 검토 중" },
  { value: "WAITING", label: "대기" },
  { value: "REVIEWING", label: "검토 중" },
  { value: "DONE", label: "처리 완료" },
  { value: "ALL", label: "전체" },
];

export const ACCOUNT_STATUS_LABEL = {
  ACTIVE: "정상",
  REGISTRATION_RESTRICTED: "서비스 등록 제한",
  SUSPENDED: "계정 이용 제한",
} as const;

export const VISIBILITY_LABEL = {
  PUBLIC: "공개",
  TEMP_HIDDEN: "임시 비공개",
  HIDDEN: "최종 비공개",
  PRIVATE: "비공개(작성자 설정)",
} as const;

/** 서비스 제작자가 정한 운영 상태. 운영진의 제재(공개 상태)와 다른 축이다 */
export const AVAILABILITY_LABEL = {
  AVAILABLE: "운영 중",
  UNAVAILABLE: "운영 중지",
} as const;

export const NOTICE_KIND_LABEL = {
  GENERAL: "일반",
  UPDATE: "업데이트",
  MAINTENANCE: "점검",
} as const;
export type NoticeKind = keyof typeof NOTICE_KIND_LABEL;

export const NOTICE_NOTIFY_LABEL = {
  NONE: "알림 보내지 않음",
  GENERAL: "일반 공지 알림(회원이 끌 수 있음)",
  OPERATION: "필수 운영 안내(끌 수 없음)",
} as const;
export type NoticeNotify = keyof typeof NOTICE_NOTIFY_LABEL;

export const NOTICE_TITLE_MAX = 100;
export const NOTICE_BODY_MAX = 5000;

/** 이력 대상 종류. 신고 대상 외에 운영 대상도 있다 */
export const AUDIT_TARGET_LABEL: Record<string, string> = {
  SERVICE: "서비스",
  REVIEW: "리뷰",
  REVIEW_REPLY: "제작자 답변",
  COMMENT: "댓글",
  PROFILE: "회원",
  TEAM: "팀",
  COLLECTION: "컬렉션",
  COMMUNITY_POST: "소통터 게시글",
  COMMUNITY_OPINION: "소통터 의견",
  POST_SERVICE: "관련 서비스 첨부",
  NOTICE: "공지",
  CAMPAIGN: "캠페인",
  INQUIRY: "문의",
  AI_SETTINGS: "AI 설정",
  WALLET: "웹전",
  WALLET_SETTINGS: "웹전 설정",
  WALLET_PRODUCT: "충전 상품",
  HYPE: "하입",
};

export const AUDIT_ACTION_LABEL: Record<string, string> = {
  RESTORE: "복구",
  HIDE: "최종 비공개",
  DELETE: "삭제",
  DISMISS: "기각",
  TEMP_HIDE: "자동 임시 비공개",
  WARNING: "경고",
  REGISTRATION_RESTRICTED: "서비스 등록 제한",
  SUSPENDED: "계정 이용 제한",
  RELEASE: "제재 해제",
  OPINIONS_DISABLE: "의견 받기 중지",
  OPINIONS_ENABLE: "의견 받기 재개",
  GLOBAL_OPINIONS_DISABLE: "소통터 전체 의견 중지",
  GLOBAL_OPINIONS_ENABLE: "소통터 전체 의견 재개",
  SUGGESTION_ANSWER: "건의 공식 답변",
  SUGGESTION_RECEIVED: "건의 상태: 접수",
  SUGGESTION_REVIEWING: "건의 상태: 검토 중",
  SUGGESTION_PLANNED: "건의 상태: 반영 예정",
  SUGGESTION_DONE: "건의 상태: 반영 완료",
  SUGGESTION_DECLINED: "건의 상태: 미반영",
  NOTICE_CREATE: "공지 작성",
  NOTICE_UPDATE: "공지 수정",
  NOTICE_PIN: "공지 고정",
  NOTICE_UNPIN: "공지 고정 해제",
  NOTICE_DELETE: "공지 삭제",
  CAMPAIGN_DISABLE: "캠페인 강제 비활성화",
  CAMPAIGN_ENABLE: "캠페인 비활성화 해제",
  QR_DISABLE: "캠페인 QR 코드 강제 비활성화",
  QR_ENABLE: "캠페인 QR 코드 비활성화 해제",
  INQUIRY_START: "문의 처리 시작",
  INQUIRY_ANSWER: "문의 답변",
  UPDATE_LIMITS: "AI 회원 일일 한도 변경",
  UPDATE_ACCESS: "AI 사용 설정 변경",
  ALLOW_USER: "AI 허용 계정 추가",
  REVOKE_USER: "AI 허용 계정 제거",
  WALLET_GRANT: "웹전 지급",
  WALLET_REVOKE: "웹전 회수",
  WALLET_SETTINGS_UPDATE: "웹전 보상·가격 변경",
  WALLET_PRODUCT_UPDATE: "테스트 충전 상품 변경",
  TEST_ACCOUNT_APPROVE: "테스트 계정 승인",
  TEST_ACCOUNT_REVOKE: "테스트 계정 철회",
  PURCHASE_RESTORE: "이용권 구매 복원",
  HYPE_STOP: "하입 강제 중단",
  HYPE_RESTORE: "하입 복원(WEBTER 귀책)",
};

export const auditTargetName = (type: string) =>
  Object.hasOwn(AUDIT_TARGET_LABEL, type) ? AUDIT_TARGET_LABEL[type] : type;

export const auditActionName = (type: string) =>
  Object.hasOwn(AUDIT_ACTION_LABEL, type) ? AUDIT_ACTION_LABEL[type] : type;

const STATE_KEY_LABEL: Record<string, string> = {
  visibility: "공개 상태",
  accountStatus: "계정 상태",
  openReports: "미처리 신고",
  deleted: "삭제",
  opinionForceDisabled: "의견 강제 중지",
  opinionsDisabled: "소통터 전체 의견 중지",
  suggestionStatus: "건의 상태",
  answered: "공식 답변",
  status: "처리 상태",
  kind: "종류",
  title: "제목",
  pinned: "상단 고정",
  notify: "알림",
  scope: "범위",
  adminDisabled: "운영진 비활성화",
  autofill: "등록 자동 채우기 한도",
  launchCheck: "Launch Check 한도",
  nubi: "누비 한도",
  enabled: "AI 사용",
  allowlistOnly: "허용 계정만",
  allowed: "허용 계정",
};

const stateValue = (value: unknown) =>
  value === true ? "예" : value === false ? "아니오" : String(value);

/** 이력의 전후 상태(JSON 문자열)를 `라벨: 값` 목록으로 풀어 쓴다. 해석할 수 없으면 빈 목록 */
export function describeState(raw: string | null | undefined): string[] {
  if (!raw) return [];
  try {
    const parsed: unknown = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed))
      return [];
    return Object.entries(parsed as Record<string, unknown>).map(
      ([key, value]) =>
        `${Object.hasOwn(STATE_KEY_LABEL, key) ? STATE_KEY_LABEL[key] : key}: ${
          key === "accountStatus" && typeof value === "string"
            ? (ACCOUNT_STATUS_LABEL[
                value as keyof typeof ACCOUNT_STATUS_LABEL
              ] ?? value)
            : key === "visibility" && typeof value === "string"
              ? (VISIBILITY_LABEL[value as keyof typeof VISIBILITY_LABEL] ??
                value)
              : stateValue(value)
        }`,
    );
  } catch {
    return [];
  }
}

/** 값이 비어 있는 조건은 빼고 쿼리 문자열을 만든다 */
export function adminQuery(
  params: Record<string, string | number | boolean | null | undefined>,
): string {
  const parts = Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== null && v !== "")
    .map(
      ([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`,
    );
  return parts.length ? `?${parts.join("&")}` : "";
}

/** 영구 삭제처럼 되돌릴 수 없는 조치인지(영향 범위 안내와 최종 확인이 필요하다) */
export const needsFinalConfirmation = (action: string) =>
  action === "DELETE" || action === "SUSPENDED";

/** 신고 대상 중 삭제 조치를 쓸 수 없는 종류(회원 프로필·팀은 숨김·복구·제재로만 다룬다) */
export const DELETE_UNAVAILABLE_TARGETS: ReadonlySet<string> = new Set([
  "PROFILE",
  "TEAM",
]);
