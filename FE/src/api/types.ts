import type { Ownership, TeamRef, TeamRole } from "./teamTypes";

/* WEBTER — 도메인 타입. 프론트가 데이터 접근 계약(WebterApi)으로 주고받는 값의 모양이며, 백엔드 HTTP API 명세를 확정한 것은 아니다. */

export type CategoryId =
  "play" | "creative" | "life" | "learn" | "tools" | "etc";
export type ProjectType = "toy" | "side" | "pro";
export type Device = "pc" | "mobile";
export type Price = "free" | "paid" | "partial";
export type OwnerKind = "solo" | "team";
export type Lang = "ko" | "en";
/** 운영 상태: 제작자가 바꾼다 */
export type UseState = "live" | "stop";
/** 공개 상태: 운영진이 정한다. public 일 때는 화면에 표시하지 않는다 */
export type PubState = "public" | "private" | "temp";
export type LinkKind =
  "github" | "instagram" | "velog" | "notion" | "naver_blog" | "tistory";
export type Grade =
  "vpos" | "pos" | "mpos" | "mixed" | "mneg" | "neg" | "vneg" | "few";
export type ThumbKind =
  | "game"
  | "study"
  | "calendar"
  | "palette"
  | "pdf"
  | "typing"
  | "api"
  | "travel"
  | "books"
  | "timer"
  | "poll"
  | "image"
  | "puzzle"
  | "board"
  | "flash"
  | "code"
  | "roulette"
  | "default";

export interface ThumbSpec {
  kind: ThumbKind;
  bg: string;
  a: string;
  b?: string;
  colors?: string[];
}

export interface PreviewSpec {
  ratio: "land" | "port";
  fit: "cover" | "contain";
  count: number;
  imgs?: string[];
}

export interface Version {
  id: string;
  ver: string;
  title: string;
  body: string;
  date: string;
}

export interface ReviewCounts {
  up: number;
  down: number;
  none: number;
}
/** 점수 집계 구간: [최근 3일, 주간, 월간] */
/** 점수 기간별 합: 3일·7일·30일·오늘(KST 0시부터) */
export type ScoreBuckets = [number, number, number, number];

/** 현재 보는 회원이 이 서비스를 다룰 수 있는지(서비스 상세·내 서비스 응답에만 있다) */
export interface ServiceViewer {
  canManage: boolean;
  canDelete: boolean;
}

export interface Service {
  id: string;
  name: string;
  tagline: string;
  desc: string;
  url: string;
  /** 개인 소유 서비스의 소유자 회원 id. 팀 소유 서비스는 빈 문자열이고 `team`에 팀이 있다 */
  owner: string;
  created: string;
  cats: CategoryId[];
  type: ProjectType;
  devices: Device[];
  price: Price;
  /** 팀 소유 서비스의 팀. 개인 소유는 null. 제재된 팀은 이름이 "비공개된 팀"이다 */
  team: TeamRef | null;
  langs: Lang[];
  tags: string[];
  github: string | null;
  use: UseState;
  stopReason: string;
  pub: PubState;
  pubReason: string;
  hasIcon: boolean;
  hasThumb: boolean;
  iconImg?: string | null;
  thumbImg?: string | null;
  previews: PreviewSpec | null;
  allowGuest: boolean;
  allowAnon: boolean;
  /** 회원이 댓글마다 익명으로 남길 수 있게 할지 */
  allowAnonComment: boolean;
  views: number;
  clicks: number;
  likes: number;
  saves: number;
  rv: ReviewCounts;
  sc: ScoreBuckets;
  versions: Version[];
  thumb: ThumbSpec;
  viewer?: ServiceViewer | null;
}

/** 공개 아이디 변경 한도 상태(서버가 계산한다). 한도는 최근 14일 안에 2번 */
export interface UsernameChange {
  /** 지금 더 바꿀 수 있는 횟수(0~2) */
  remaining: number;
  /** 한도를 모두 썼을 때 다시 바꿀 수 있게 되는 시각(ISO). 바꿀 수 있으면 null */
  nextChangeAt: string | null;
}

export interface User {
  id: string;
  nick: string;
  handle: string;
  color: string;
  bio: string;
  /** 로그인 계정 이메일(본인에게만 내려온다) */
  email?: string;
  /** 프로필에 공개하는 연락 이메일(선택). 로그인 이메일과 별개다 */
  contactEmail?: string | null;
  /** 자체 상세 분석(선택) 동의 여부. 외부 운영 분석 동의와 별개다 */
  analyticsConsent?: boolean;
  role?: "USER" | "ADMIN";
  profileModerated?: boolean;
  /** 서버가 계산한 공개 집계(공개 개인·소속 팀 서비스 수, 받은 좋아요). 프로필 조회로 받은 경우에만 있다 */
  stats?: { serviceCount: number; receivedLikes: number };
  /** 공개 프로필(소개·사진·집계)을 서버에서 받아 왔는지. 서비스 응답의 축약 제작자 정보와 구분한다 */
  profileLoaded?: boolean;
  links: [LinkKind, string][];
  interests?: CategoryId[];
  avatarImg?: string | null;
  /** 공개 아이디 변경 한도(본인에게만 내려온다) */
  usernameChange?: UsernameChange;
  /** 목업에서 아이디를 바꾼 날짜(YYYY-MM-DD). usernameChange 를 계산하는 데 쓴다 */
  handleChanges?: string[];
}

export type ReviewAuthorKind = "member" | "anon" | "guest" | "left" | "maker";
export type Rate = "up" | "down" | "none";

/** 작성자 ID를 공개하지 않는 경우에도 현재 회원의 권한을 구분한다 */
export interface InteractionPermissions {
  mine: boolean;
  canEdit: boolean;
  canDelete: boolean;
  canReply: boolean;
}

export interface ReviewVotes {
  up: number;
  down: number;
  mine: "up" | "down" | null;
}

export interface Review {
  id: string;
  sid: string;
  /** 작성자. member·anon·maker 는 uid, guest 는 가림 처리된 ip */
  a: { kind: ReviewAuthorKind; uid?: string; ip?: string };
  rate: Rate | null;
  date: string;
  text: string;
  reply?: {
    id?: string;
    text: string;
    date: string;
    edited?: boolean;
    withdrawn?: boolean;
    /** 답글을 단 제작자(등록자 또는 팀원)의 회원 id. 탈퇴했으면 없다. 목업에는 없고 등록자로 본다 */
    uid?: string;
  };
  permissions?: InteractionPermissions & { canVote: boolean };
  votes?: ReviewVotes;
  fresh?: boolean;
  edited?: boolean;
}

export type CommentAuthorKind = "member" | "anon" | "left";

/** 서비스 상세의 댓글. 리뷰와 별개이고 평가·집계에 영향을 주지 않는다 */
export interface Comment {
  id: string;
  sid: string;
  /** 답글이면 원 댓글의 id. 답글은 한 단계까지만 둔다 */
  parent: string | null;
  /** 작성자. anon 도 본인 확인을 위해 uid 를 가진다(화면에는 보이지 않는다) */
  a: { kind: CommentAuthorKind; uid?: string };
  date: string;
  text: string;
  edited?: boolean;
  /** 답글이 달린 댓글을 지우면 자리만 남긴다 */
  deleted?: boolean;
  permissions?: InteractionPermissions;
  replyCount?: number;
  /** 추천: 수, 내 추천 여부, 지금 누를 수 있는지(본인·삭제된 댓글·비회원은 누를 수 없다) */
  reaction?: CommentReaction;
  fresh?: boolean;
}
export interface CommentReaction {
  count: number;
  mine: boolean;
  canReact: boolean;
}
export interface CommentInput {
  text: string;
  anon?: boolean;
}

export type ReviewRole = "member" | "maker" | "guest";
export interface ReviewInput {
  rate: Rate | null;
  text: string;
  anon?: boolean;
}

/** 서비스 등록·수정 폼이 서버로 보내는 값 */
export type ServiceInput = Pick<
  Service,
  | "name"
  | "tagline"
  | "url"
  | "cats"
  | "type"
  | "devices"
  | "price"
  | "desc"
  | "tags"
  | "github"
  | "langs"
  | "hasIcon"
  | "hasThumb"
  | "previews"
  | "allowGuest"
  | "allowAnon"
  | "allowAnonComment"
> & {
  iconImg: string | null;
  thumbImg: string | null;
  registrationDraftRevision?: string;
  /** 등록할 때만 보낸다(개인·기존 팀·새 팀). 수정에서는 소유 주체를 바꿀 수 없다 */
  ownership?: Ownership;
};

/** 등록 화면의 미완성 입력. 실제 서비스 등록 DTO와 달리 빈 값을 허용한다. */
export interface RegistrationFormState {
  name: string;
  tagline: string;
  url: string;
  cats: CategoryId[];
  type: ProjectType | "";
  devices: Device[];
  price: Price | "";
  owner: OwnerKind | "";
  /** 팀으로 등록할 때 고른 기존 팀 id, "new"는 새 팀 만들기 */
  teamChoice: string;
  newTeamName: string;
  newTeamHandle: string;
  desc: string;
  tags: string[];
  github: string;
  langs: Lang[];
  iconImg: string | null;
  thumbImg: string | null;
  pv: string[];
  pvRatio: "land" | "port";
  pvFit: "cover" | "contain";
  allowGuest: boolean;
  allowAnon: boolean;
  allowAnonComment: boolean;
  agree: boolean;
}

export interface SessionState {
  meId: string | null;
  likes: string[];
  saves: string[];
  /** 'review:r2' 처럼 type:id 형식 */
  reported: string[];
  guestReviewed: string[];
  todayCount: number;
}

/**
 * 알림 종류: 내 서비스에 리뷰·댓글, 내 댓글에 답글, 내 리뷰에 제작자 답변, 서비스 임시 비공개,
 * 팀 초대 받음·내가 보낸 초대의 수락·거절 결과
 */
export type NotificationKind =
  | "review"
  | "comment"
  | "reply"
  | "maker-reply"
  | "hidden"
  | "unhidden"
  | "blocked"
  | "content-hidden"
  | "restricted"
  | "invite"
  | "invite-accepted"
  | "invite-declined"
  | "team-role"
  | "team-removed"
  | "team-deleted"
  | "team-empty"
  | "collection-hidden"
  | "collection-unhidden"
  /** 팔로우한 제작자(개인·팀)의 새 서비스 */
  | "follow-service"
  | "redeploy-request"
  /** 구독한 서비스의 제작 일지 신규 공개·버전 추가 */
  | "service-news"
  /** 누가 나를 팔로우함 */
  | "new-follower"
  | "redeploy-done"
  /** 아래는 소통터·건의·공지·필수 안내(발행은 각 기능이 공통 알림 구조로 한다) */
  | "community-launch"
  | "post-opinion"
  | "suggestion-status"
  | "notice"
  | "account-security"
  | "inquiry-answer"
  | "operation-notice";
/** 팀 초대의 처리 상태. 수락·거절 뒤에도 알림은 남고 상태만 바뀐다 */
export type InviteStatus =
  "PENDING" | "ACCEPTED" | "DECLINED" | "CANCELED" | "EXPIRED";
export interface Notification {
  id: string;
  kind: NotificationKind;
  /** 알림을 일으킨 회원(익명·비회원·운영 처리 알림에는 없다) */
  actor?: string;
  sid: string;
  /** 서버가 내려 준 서비스 이름(서비스 목록에 없는 서비스의 알림에 쓴다) */
  serviceName?: string;
  date: string;
  /** 서버가 정한 작성 시각(ISO). 목록을 이어 붙일 때 순서를 맞추는 데 쓴다 */
  createdAt?: string;
  read: boolean;
  /** 리뷰·댓글·답글 내용 일부 */
  quote?: string;
  /** 알림이 가리키는 리뷰·댓글(상세에서 해당 항목으로 이동·강조할 때 쓴다) */
  reviewId?: string;
  commentId?: string;
  /** 운영 처리 알림이 가리키는 대상 종류(content-hidden 에서 리뷰·답글·댓글·프로필을 구분한다) */
  targetKind?:
    | "SERVICE"
    | "REVIEW"
    | "REVIEW_REPLY"
    | "REFLECTION"
    | "VERSION"
    | "COMMENT"
    | "PROFILE"
    | "TEAM"
    | "COLLECTION"
    | "POST"
    | "NOTICE"
    | "SUGGESTION"
    | "INQUIRY"
    | "OPERATION"
    | "ACCOUNT";
  /** 소통터 글·공지·건의 같은 후속 기능 대상의 ID와 제목 */
  refId?: string;
  title?: string;
  /** 팀 초대 알림이 가리키는 초대(invite 종류) */
  invite?: { id: string; status: InviteStatus };
  /** 팀 알림이 가리키는 팀(삭제된 팀이면 이름만 남는다) */
  team?: { id: string; name: string; publicId: string | null };
  /** 역할 변경 알림의 새 역할 */
  role?: TeamRole;
  /** 컬렉션 알림이 가리키는 컬렉션 */
  collection?: { id: string; title: string };
}

export interface Snapshot {
  users: Record<string, User>;
  services: Service[];
  reviews: Review[];
  comments: Comment[];
  notifications: Notification[];
  /** 이미 사용 중인 아이디 목록(실서비스에서는 중복 확인 API로 대체) */
  takenHandles: string[];
  session: SessionState;
}

/** 약관·확인 문구의 종류와 버전. 가입 요청에 동의한 버전을 실어 보낸다 */
export interface PolicyVersion {
  documentType: string;
  version: string;
}

export interface SignupInput {
  handle: string;
  nick: string;
  interests: CategoryId[];
  /** 실제 가입에서 동의한 문서 버전. 목업은 쓰지 않는다 */
  consents?: PolicyVersion[];
}

export type UrlServerCheck =
  | { state: "ok"; msg: string }
  | { state: "dup"; msg: string }
  | { state: "unreachable"; msg: string }
  | { state: "format"; msg: string };
