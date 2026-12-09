import { realAuth } from "./auth/config";
import {
  deleteJson,
  getBlobUrl,
  getJson,
  postForm,
  postJson,
  putJson,
} from "./auth/http";
import { ApiError } from "./errors";

export type Board = "USER" | "DEVELOPER" | "SUGGESTION";
export type VoteChoice = "YES" | "CONDITIONAL" | "NO";
export type SuggestionStatus =
  "RECEIVED" | "REVIEWING" | "PLANNED" | "DONE" | "DECLINED";
export type InquiryKind =
  "ACCOUNT" | "SERVICE_REGISTRATION" | "BUG" | "SANCTION" | "OTHER";
export type InquiryStatus = "RECEIVED" | "IN_PROGRESS" | "ANSWERED";

export interface PostAuthor {
  id: string;
  handle: string | null;
  nickname: string;
  avatarUrl: string | null;
  moderated: boolean;
}

/** 목록의 포스트잇 카드. reactionCount 는 To.제작자·건의는 공감 수, To.사용자는 출시 알림 신청 수 */
export interface PostCardData {
  id: string;
  board: Board;
  title: string;
  author: PostAuthor;
  createdAt: string;
  opinionCount: number;
  serviceCount: number;
  reactionCount: number;
  viewerReacted: boolean;
  launched: boolean;
  suggestionStatus: SuggestionStatus | null;
  answered: boolean;
}

/** 내가 쓴 의견 한 건과 그 의견이 달린 글 */
export interface MyOpinionItem {
  id: string;
  content: string;
  createdAt: string;
  service: ServiceCardData | null;
  postId: string;
  postTitle: string;
  board: Board;
}

export interface PostPage {
  items: PostCardData[];
  nextCursor: string | null;
}

export interface ServiceCardData {
  id: string;
  name: string;
  tagline: string;
  iconUrl: string | null;
}

export interface AttachedService {
  attachmentId: string;
  service: ServiceCardData;
  attachedBy: PostAuthor | null;
  canRemove: boolean;
  createdAt: string;
}

export interface PollCount {
  count: number;
  percent: number;
}

export interface PollData {
  open: boolean;
  total: number;
  yes: PollCount;
  conditional: PollCount;
  no: PollCount;
  myChoice: VoteChoice | null;
}

export interface LaunchCard {
  service: ServiceCardData | null;
  message: string | null;
  sentAt: string;
}

export interface MyOpinion {
  id: string;
  content: string;
  visibility: string;
  /** 의견에 첨부한 서비스 */
  service?: ServiceCardData | null;
}

export interface PostDetail {
  id: string;
  board: Board;
  title: string;
  body: string;
  images: string[];
  author: PostAuthor;
  createdAt: string;
  updatedAt: string;
  viewerIsAuthor: boolean;
  viewerReacted: boolean;
  reactionCount: number;
  opinionCount: number;
  opinionEnabled: boolean;
  opinionBlockedByAdmin: boolean;
  surveyUrl: string | null;
  poll: PollData | null;
  editLocked: boolean;
  launch: LaunchCard | null;
  launched: boolean;
  services: AttachedService[];
  suggestionStatus: SuggestionStatus | null;
  officialAnswer: string | null;
  answeredAt: string | null;
  myOpinion: MyOpinion | null;
  visibility: string;
}

export interface OpinionData {
  id: string;
  content: string;
  author: PostAuthor;
  createdAt: string;
  mine: boolean;
  /** 의견에 첨부한 서비스(공개 서비스만) */
  service?: ServiceCardData | null;
}

export interface OpinionPage {
  items: OpinionData[];
  nextCursor: string | null;
}

export interface PostInput {
  title: string;
  body: string;
  images: string[];
  surveyUrl?: string;
}

export interface LaunchTarget {
  id: string;
  name: string;
  iconUrl: string | null;
}

export interface LaunchResult {
  recipientCount: number;
  delivered: number;
  launch: LaunchCard | null;
}

export interface AttachmentInfo {
  id: string;
  contentType: string;
  size: number;
}

export interface InquiryRequester {
  id: string;
  username: string;
  nickname: string;
}

export interface InquirySummary {
  id: string;
  kind: InquiryKind;
  appeal: boolean;
  title: string;
  status: InquiryStatus;
  createdAt: string;
  answeredAt: string | null;
  requester: InquiryRequester | null;
}

export interface InquiryDetail {
  id: string;
  kind: InquiryKind;
  appeal: boolean;
  appealAccountStatus: string | null;
  title: string;
  body: string;
  status: InquiryStatus;
  answer: string | null;
  createdAt: string;
  updatedAt: string;
  answeredAt: string | null;
  attachments: AttachmentInfo[];
  requester: InquiryRequester | null;
}

export interface InquiryInput {
  kind: InquiryKind;
  title: string;
  body: string;
  attachmentIds: number[];
}

export interface SanctionOverview {
  accountStatus: "ACTIVE" | "REGISTRATION_RESTRICTED" | "SUSPENDED";
  restrictionReason: string | null;
  history: { type: string; reason: string; createdAt: string }[];
  appeals: InquirySummary[];
}

const PREVIEW =
  "미리보기 화면에서는 쓸 수 없어요. 서버에 연결하면 이용할 수 있어요.";
const previewOnly = <T>(): Promise<T> =>
  Promise.reject(new ApiError("rule", PREVIEW));

const base = "/api/community";

/** 소통터(사용자·To.사용자, 공개 건의). 서버가 없는 미리보기에서는 빈 목록만 보여 준다 */
export const communityApi = {
  list: (opts: {
    board: Board;
    q?: string;
    sort?: "latest" | "oldest" | "reactions";
    cursor?: string;
  }): Promise<PostPage> => {
    if (!realAuth) return Promise.resolve({ items: [], nextCursor: null });
    const p = new URLSearchParams({ board: opts.board, limit: "24" });
    if (opts.q) p.set("q", opts.q);
    if (opts.sort) p.set("sort", opts.sort);
    if (opts.cursor) p.set("cursor", opts.cursor);
    return getJson<PostPage>(`${base}/posts?${p}`);
  },
  /** 내가 쓴 소통터 글(운영 조치로 숨겨진 글도 본인에게는 보인다) */
  myPosts: (): Promise<PostCardData[]> =>
    realAuth
      ? getJson<PostCardData[]>(`${base}/my/posts`)
      : Promise.resolve([]),
  /** 내가 소통터 글에 남긴 의견(최신순) */
  myOpinions: (): Promise<MyOpinionItem[]> =>
    realAuth
      ? getJson<MyOpinionItem[]>(`${base}/my/opinions`)
      : Promise.resolve([]),
  detail: (id: string): Promise<PostDetail> =>
    realAuth
      ? getJson<PostDetail>(`${base}/posts/${id}`)
      : Promise.reject(new ApiError("notFound")),
  create: (
    board: Board,
    input: PostInput & { opinionEnabled?: boolean; pollEnabled?: boolean },
  ) =>
    realAuth
      ? postJson<PostDetail>(`${base}/posts`, { board, ...input })
      : previewOnly<PostDetail>(),
  update: (id: string, input: PostInput) =>
    realAuth
      ? putJson<PostDetail>(`${base}/posts/${id}`, input)
      : previewOnly<PostDetail>(),
  remove: (id: string) =>
    realAuth ? deleteJson<null>(`${base}/posts/${id}`) : previewOnly<null>(),
  setOpinionEnabled: (id: string, enabled: boolean) =>
    realAuth
      ? putJson<PostDetail>(`${base}/posts/${id}/opinion-setting`, { enabled })
      : previewOnly<PostDetail>(),
  /** 공감(To.제작자·건의) 또는 출시 알림 신청(To.사용자) */
  react: (post: { id: string; board: Board }, on: boolean) => {
    if (!realAuth) return previewOnly<{ active: boolean; count: number }>();
    const path =
      post.board === "DEVELOPER"
        ? `${base}/posts/${post.id}/launch-subscription`
        : `${base}/posts/${post.id}/empathy`;
    return on
      ? putJson<{ active: boolean; count: number }>(path)
      : deleteJson<{ active: boolean; count: number }>(path);
  },
  vote: (id: string, choice: VoteChoice) =>
    realAuth
      ? putJson<PollData>(`${base}/posts/${id}/vote`, { choice })
      : previewOnly<PollData>(),
  cancelVote: (id: string) =>
    realAuth
      ? deleteJson<PollData>(`${base}/posts/${id}/vote`)
      : previewOnly<PollData>(),
  closePoll: (id: string) =>
    realAuth
      ? postJson<PollData>(`${base}/posts/${id}/poll/close`)
      : previewOnly<PollData>(),
  opinions: (id: string, cursor?: string): Promise<OpinionPage> =>
    realAuth
      ? getJson<OpinionPage>(
          `${base}/posts/${id}/opinions?limit=30${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`,
        )
      : Promise.resolve({ items: [], nextCursor: null }),
  saveOpinion: (id: string, content: string, serviceId?: string) =>
    realAuth
      ? putJson<OpinionData>(`${base}/posts/${id}/opinions/mine`, {
          content,
          ...(serviceId ? { serviceId: Number(serviceId) } : {}),
        })
      : previewOnly<OpinionData>(),
  deleteOpinion: (id: string) =>
    realAuth
      ? deleteJson<null>(`${base}/posts/${id}/opinions/mine`)
      : previewOnly<null>(),
  attach: (id: string, serviceId: string) =>
    realAuth
      ? postJson<PostDetail>(`${base}/posts/${id}/services`, {
          serviceId: Number(serviceId),
        })
      : previewOnly<PostDetail>(),
  detach: (id: string, attachmentId: string) =>
    realAuth
      ? deleteJson<PostDetail>(`${base}/posts/${id}/services/${attachmentId}`)
      : previewOnly<PostDetail>(),
  launchTargets: (): Promise<LaunchTarget[]> =>
    realAuth
      ? getJson<LaunchTarget[]>(`${base}/my/launch-services`)
      : Promise.resolve([]),
  launchPreview: (postId: string) =>
    realAuth
      ? getJson<{ recipientCount: number; alreadySent: boolean }>(
          `${base}/my/launch-preview?postId=${postId}`,
        )
      : previewOnly<{ recipientCount: number; alreadySent: boolean }>(),
  launch: (
    postId: string,
    input: { serviceId: string; message: string; expectedRecipients: number },
  ) =>
    realAuth
      ? postJson<LaunchResult>(`${base}/posts/${postId}/launch`, {
          serviceId: Number(input.serviceId),
          message: input.message,
          expectedRecipients: input.expectedRecipients,
        })
      : previewOnly<LaunchResult>(),
};

/** 비공개 운영 문의와 제재 이의 제기. 작성자 본인과 운영진만 볼 수 있다 */
export const inquiryApi = {
  list: (): Promise<InquirySummary[]> =>
    realAuth
      ? getJson<InquirySummary[]>("/api/inquiries")
      : Promise.resolve([]),
  detail: (id: string): Promise<InquiryDetail> =>
    realAuth
      ? getJson<InquiryDetail>(`/api/inquiries/${id}`)
      : Promise.reject(new ApiError("notFound")),
  create: (input: InquiryInput) =>
    realAuth
      ? postJson<InquiryDetail>("/api/inquiries", input)
      : previewOnly<InquiryDetail>(),
  update: (id: string, input: InquiryInput) =>
    realAuth
      ? putJson<InquiryDetail>(`/api/inquiries/${id}`, input)
      : previewOnly<InquiryDetail>(),
  cancel: (id: string) =>
    realAuth ? deleteJson<null>(`/api/inquiries/${id}`) : previewOnly<null>(),
  /** 첨부 이미지를 비공개 경로에 올린다. 돌려받은 id 를 문의 등록·수정에 넘긴다 */
  upload: (file: File) => {
    if (!realAuth) return previewOnly<AttachmentInfo>();
    const form = new FormData();
    form.append("file", file);
    return postForm<AttachmentInfo>("/api/inquiries/attachments", form);
  },
  /** 인증된 요청으로 첨부를 받아 화면에 띄울 임시 주소를 만든다 */
  attachmentUrl: (inquiryId: string, attachmentId: string) =>
    getBlobUrl(`/api/inquiries/${inquiryId}/attachments/${attachmentId}`),
  sanction: (): Promise<SanctionOverview> =>
    realAuth
      ? getJson<SanctionOverview>("/api/me/sanction")
      : Promise.resolve({
          accountStatus: "ACTIVE",
          restrictionReason: null,
          history: [],
          appeals: [],
        }),
  appeal: (body: string) =>
    realAuth
      ? postJson<InquiryDetail>("/api/me/sanction/appeals", { body })
      : previewOnly<InquiryDetail>(),
  appealDetail: (id: string) =>
    realAuth
      ? getJson<InquiryDetail>(`/api/me/sanction/appeals/${id}`)
      : Promise.reject(new ApiError("notFound")),
};
