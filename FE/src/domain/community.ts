import type {
  Board,
  InquiryKind,
  InquiryStatus,
  SuggestionStatus,
  VoteChoice,
} from "@/api/community";

export const TITLE_MAX = 60;
export const BODY_MAX = 5000;
export const IMAGE_MAX = 5;
export const OPINION_MAX = 300;
export const LAUNCH_MESSAGE_MAX = 200;
export const ATTACH_PER_MEMBER = 3;
export const DAILY_POST_LIMIT = 5;

export const BOARD_LABEL: Record<Board, string> = {
  USER: "사용자 게시판",
  DEVELOPER: "개발자 게시판",
  SUGGESTION: "웹터 건의",
};

export const BOARD_DESC: Record<Board, string> = {
  USER: "이런 서비스가 있으면 좋겠다는 바람이나 풀고 싶은 문제를 포스트잇처럼 붙여요.",
  DEVELOPER: "만들고 싶은 서비스를 올려 사용 의향을 확인하고, 출시하면 알려요.",
  SUGGESTION: "웹터 개선 제안과 오류를 공개로 남기고 공감을 모아요.",
};

/** 반응 버튼 이름. 사용자 게시판·건의는 공감, 개발자 게시판은 출시 알림 */
export const reactionLabel = (board: Board, on: boolean) =>
  board === "DEVELOPER"
    ? on
      ? "알림 신청 중"
      : "출시 알림 신청"
    : on
      ? "공감함"
      : "공감";

export const SORT_LABEL = (board: Board) => ({
  latest: "최신순",
  reactions: board === "DEVELOPER" ? "알림 신청순" : "공감순",
});

export const SUGGESTION_STATUS_LABEL: Record<SuggestionStatus, string> = {
  RECEIVED: "접수",
  REVIEWING: "검토 중",
  PLANNED: "반영 예정",
  DONE: "반영 완료",
  DECLINED: "미반영",
};

export const VOTE_LABEL: Record<VoteChoice, string> = {
  YES: "사용 의향 있음",
  CONDITIONAL: "조건부 있음",
  NO: "없음",
};

export const VOTE_ORDER: VoteChoice[] = ["YES", "CONDITIONAL", "NO"];

export const INQUIRY_KIND_LABEL: Record<InquiryKind, string> = {
  ACCOUNT: "계정",
  SERVICE_REGISTRATION: "서비스 등록",
  BUG: "기능 오류",
  SANCTION: "신고·제재",
  OTHER: "기타",
};

export const INQUIRY_STATUS_LABEL: Record<InquiryStatus, string> = {
  RECEIVED: "접수",
  IN_PROGRESS: "처리 중",
  ANSWERED: "답변 완료",
};

export const SANCTION_ACTION_LABEL: Record<string, string> = {
  WARNING: "경고",
  REGISTRATION_RESTRICTED: "서비스 등록 제한",
  SUSPENDED: "이용 정지",
  HIDE: "콘텐츠 비공개",
  DELETE: "콘텐츠 삭제",
  RESTORE: "비공개 해제",
  DISMISS: "신고 기각",
};

/** 저채도 포스트잇 색. 글 번호로 정해 새로고침해도 같은 색을 쓴다 */
const NOTE_COLORS = [
  "bg-butter-50 border-butter",
  "bg-navy-50 border-navy-100",
  "bg-wine-25 border-wine-100",
  "bg-ivory border-border-strong",
] as const;

export const noteColor = (id: string) =>
  NOTE_COLORS[
    Number(id.replace(/\D/g, "").slice(-6) || 0) % NOTE_COLORS.length
  ];

export const isBoard = (v: string | undefined): v is Board =>
  v === "USER" || v === "DEVELOPER" || v === "SUGGESTION";
