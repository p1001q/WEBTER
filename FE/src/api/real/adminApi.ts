import { adminQuery, type NoticeKind, type NoticeNotify } from "@/domain/admin";
import type { ReportRef } from "@/domain/report";
import type {
  Board,
  InquiryDetail,
  InquirySummary,
  SuggestionStatus,
} from "../community";
import {
  deleteJson,
  getBlobUrl,
  getJson,
  postJson,
  putJson,
} from "../auth/http";

export interface AiLimits {
  autofill: number;
  launchCheck: number;
  nubi: number;
}

export interface AiAdminSettings {
  limits: AiLimits;
  budget: {
    month: string;
    budgetKrw: number;
    spentKrw: number;
    reservedKrw: number;
    successCount: number;
    failedCount: number;
  };
  access: {
    enabled: boolean;
    allowlistOnly: boolean;
    allowedUsers: { userId: string; username: string; nickname: string }[];
  };
}

export interface AdminPage<T> {
  items: T[];
  page: number;
  hasNext: boolean;
}

export interface TargetPreview {
  title: string;
  content: string | null;
  authorId: string | null;
  serviceId: string | null;
  visibility: "PUBLIC" | "TEMP_HIDDEN" | "HIDDEN";
  hiddenReason: string | null;
}

export interface ReportGroup {
  target: ReportRef;
  reportCount: number;
  pendingCount: number;
  latestAt: string;
  status: "WAITING" | "REVIEWING" | "DONE";
  temporarilyHidden: boolean;
  title: string | null;
}

export interface ReportEntry {
  id: string;
  reason: string;
  detail: string | null;
  status: "OPEN" | "RESOLVED" | "DISMISSED";
  createdAt: string;
  reviewedAt: string | null;
  resolutionNote: string | null;
}

/** 이력의 대상. 신고 대상 외에 공지·캠페인·문의도 있어 종류를 문자열로 둔다 */
export interface ActionTarget {
  targetType: string;
  targetId: string;
}

export interface ModerationAction {
  id: string;
  target: ActionTarget;
  type: string;
  reason: string;
  actorId: string | null;
  actorName: string | null;
  automatic: boolean;
  createdAt: string;
  before: string | null;
  after: string | null;
}

export interface ReportDetail {
  target: ReportRef;
  preview: TargetPreview | null;
  reportCount: number;
  pendingCount: number;
  reasons: { reason: string; count: number }[];
  reports: AdminPage<ReportEntry>;
  status: "WAITING" | "REVIEWING" | "DONE";
  actions: ModerationAction[];
}

export interface DeleteImpact {
  target: ReportRef;
  title: string;
  deletable: boolean;
  items: { label: string; count: number }[];
}

export type ModerationDecision = "RESTORE" | "HIDE" | "DELETE" | "DISMISS";
export type Sanction = "WARNING" | "REGISTRATION_RESTRICTED" | "SUSPENDED";

// ---- 대시보드·회원·자산 ----

export interface Dashboard {
  range: string;
  totals: {
    members: number;
    services: number;
    teams: number;
    collections: number;
    communityPosts: number;
  };
  pending: {
    openReportTargets: number;
    openReports: number;
    temporarilyHidden: number;
    unansweredInquiries: number;
    newSuggestions: number;
  };
  trend: { date: string; newMembers: number; newServices: number }[];
}

export interface MemberRow {
  id: string;
  username: string;
  nickname: string;
  role: "USER" | "ADMIN";
  accountStatus: "ACTIVE" | "REGISTRATION_RESTRICTED" | "SUSPENDED";
  restrictionReason: string | null;
  createdAt: string;
  serviceCount: number;
  openReports: number;
}

export interface AssetRef {
  id: string;
  name: string;
  visibility: string;
  availability: string;
}

export interface MemberDetail {
  id: string;
  username: string;
  nickname: string;
  bio: string | null;
  role: "USER" | "ADMIN";
  accountStatus: MemberRow["accountStatus"];
  restrictionReason: string | null;
  visibility: string;
  maskedEmail: string | null;
  createdAt: string;
  teams: { id: number; publicId: string; name: string; role: string }[];
  services: AssetRef[];
  collections: AssetRef[];
  communityPosts: number;
  openReports: number;
  totalReports: number;
  sanctions: { type: string; reason: string; createdAt: string }[];
}

export interface OwnerRef {
  kind: "USER" | "TEAM";
  id: string;
  name: string | null;
}

export interface ServiceRow {
  id: number;
  name: string;
  owner: OwnerRef;
  categories: string[];
  visibility: TargetPreview["visibility"];
  hiddenReason: string | null;
  availability: "AVAILABLE" | "UNAVAILABLE";
  unavailableReason: string | null;
  createdAt: string;
  openReports: number;
  totalReports: number;
}

export interface TeamRow {
  id: number;
  publicId: string;
  name: string;
  visibility: TargetPreview["visibility"];
  hiddenReason: string | null;
  memberCount: number;
  serviceCount: number;
  collectionCount: number;
  createdAt: string;
  openReports: number;
}

export interface TeamDetail {
  team: TeamRow;
  members: { id: string; username: string; nickname: string; role: string }[];
  services: AssetRef[];
  collections: AssetRef[];
}

export interface CollectionRow {
  id: number;
  title: string;
  owner: OwnerRef;
  visibility: "PUBLIC" | "PRIVATE";
  moderationStatus: "NORMAL" | "TEMP_HIDDEN" | "HIDDEN";
  hiddenReason: string | null;
  itemCount: number;
  createdAt: string;
  openReports: number;
}

export interface CollectionDetail {
  collection: CollectionRow;
  services: AssetRef[];
}

// ---- 소통터·문의 ----

export interface PostRow {
  id: number;
  board: Board;
  title: string;
  authorId: string | null;
  authorNickname: string | null;
  visibility: TargetPreview["visibility"];
  opinionEnabled: boolean;
  opinionForceDisabled: boolean;
  suggestionStatus: SuggestionStatus | null;
  answered: boolean;
  opinionCount: number;
  openReports: number;
  createdAt: string;
}

export interface OpinionRow {
  id: number;
  authorId: string | null;
  authorNickname: string | null;
  content: string;
  visibility: TargetPreview["visibility"];
  hiddenReason: string | null;
  createdAt: string;
}

export interface LaunchResult {
  postId: number;
  postTitle: string;
  serviceId: number | null;
  message: string | null;
  recipientCount: number;
  subscribers: number;
  sentAt: string;
  sentByNickname: string | null;
}

export interface PostInsights {
  postId: number;
  board: Board;
  votes: { yes: number; conditional: number; no: number; total: number };
  pollClosed: boolean;
  subscribers: number;
  launch: LaunchResult | null;
}

// ---- 카테고리·태그 ----

export interface CategoryCount {
  id: number;
  code: string;
  name: string;
  active: boolean;
  services: number;
  publicServices: number;
}

export interface TagCount {
  id: number;
  name: string;
  services: number;
  publicServices: number;
}

// ---- 공지 ----

export interface AdminNotice {
  id: number;
  kind: NoticeKind;
  title: string;
  pinned: boolean;
  notifyMode: NoticeNotify;
  notifiedAt: string | null;
  notifiedCount: number | null;
  createdAt: string;
  updatedAt: string;
}

export interface NoticeInput {
  kind: NoticeKind;
  title: string;
  body: string;
  pinned?: boolean;
  notifyMode?: NoticeNotify;
}

export interface AdminCampaign {
  id: number;
  ownerId: string;
  targetType: "SERVICE" | "COLLECTION";
  targetId: string;
  name: string;
  channel: string;
  status: string;
  qrAdminDisabled: boolean;
  qrStatus: string;
  createdAt: string;
  adminDisabledAt: string | null;
}

const reportsPath = "/api/admin/reports";
const detailPath = ({ targetType, targetId }: ReportRef) =>
  `${reportsPath}/${targetType}/${encodeURIComponent(targetId)}`;
const enc = encodeURIComponent;
// 기본 조회 뒤에 덧붙이는 선택 조건(비어 있으면 아무것도 붙이지 않는다)
const extra = (filter: Record<string, string | undefined>) =>
  Object.entries(filter)
    .filter(([, v]) => v)
    .map(([k, v]) => `&${enc(k)}=${enc(v as string)}`)
    .join("");

export const adminApi = {
  // 통합 신고
  reports: (
    page: number,
    pendingOnly: boolean,
    filter: { status?: string; type?: string } = {},
  ) =>
    getJson<{
      groups: AdminPage<ReportGroup>;
      pendingCount: number;
      reviewingCount: number;
    }>(
      `${reportsPath}?page=${page}&pendingOnly=${pendingOnly}${extra(filter)}`,
    ),
  detail: (target: ReportRef, page: number) =>
    getJson<ReportDetail>(`${detailPath(target)}?page=${page}`),
  startReview: (target: ReportRef) =>
    postJson<null>(`${detailPath(target)}/review`),
  deleteImpact: (target: ReportRef) =>
    getJson<DeleteImpact>(`${detailPath(target)}/delete-impact`),
  temporarilyHidden: (page: number) =>
    getJson<AdminPage<{ target: ReportRef; preview: TargetPreview }>>(
      `/api/admin/temporarily-hidden?page=${page}`,
    ),
  history: (page: number) =>
    getJson<AdminPage<ModerationAction>>(
      `/api/admin/moderation-actions?page=${page}`,
    ),
  auditLog: (
    page: number,
    filter: { targetType?: string; actionType?: string } = {},
  ) =>
    getJson<AdminPage<ModerationAction>>(
      `/api/admin/audit-log${adminQuery({ page, ...filter })}`,
    ),
  /** confirmed 는 영구 삭제처럼 되돌릴 수 없는 조치에서 영향 범위를 보고 최종 확인했다는 표시다 */
  resolve: (
    target: ReportRef,
    action: ModerationDecision,
    reason: string,
    confirmed?: boolean,
  ) =>
    postJson<ModerationAction>(`${detailPath(target)}/actions`, {
      action,
      reason,
      ...(confirmed === undefined ? {} : { confirmed }),
    }),
  sanction: (
    id: string,
    action: Sanction,
    reason: string,
    confirmed?: boolean,
  ) =>
    postJson<ModerationAction>(`/api/admin/users/${enc(id)}/sanctions`, {
      action,
      reason,
      ...(confirmed === undefined ? {} : { confirmed }),
    }),
  releaseSanction: (id: string, reason: string) =>
    postJson<ModerationAction>(
      `/api/admin/users/${enc(id)}/sanctions/release`,
      { reason },
    ),

  // 대시보드·회원·자산(조회)
  dashboard: (range: string) =>
    getJson<Dashboard>(`/api/admin/dashboard${adminQuery({ range })}`),
  members: (
    page: number,
    f: { q?: string; status?: string; from?: string; to?: string },
  ) =>
    getJson<AdminPage<MemberRow>>(
      `/api/admin/members${adminQuery({ page, ...f })}`,
    ),
  member: (id: string) =>
    getJson<MemberDetail>(`/api/admin/members/${enc(id)}`),
  services: (
    page: number,
    f: {
      q?: string;
      visibility?: string;
      availability?: string;
      categoryId?: string;
      from?: string;
      to?: string;
    },
  ) =>
    getJson<AdminPage<ServiceRow>>(
      `/api/admin/services${adminQuery({ page, ...f })}`,
    ),
  teams: (
    page: number,
    f: { q?: string; visibility?: string; from?: string; to?: string },
  ) =>
    getJson<AdminPage<TeamRow>>(
      `/api/admin/teams${adminQuery({ page, ...f })}`,
    ),
  team: (id: number) => getJson<TeamDetail>(`/api/admin/teams/${id}`),
  collections: (
    page: number,
    f: {
      q?: string;
      visibility?: string;
      moderation?: string;
      from?: string;
      to?: string;
    },
  ) =>
    getJson<AdminPage<CollectionRow>>(
      `/api/admin/collections${adminQuery({ page, ...f })}`,
    ),
  collection: (id: number) =>
    getJson<CollectionDetail>(`/api/admin/collections/${id}`),

  // 소통터
  posts: (
    page: number,
    f: { board?: string; q?: string; visibility?: string },
  ) =>
    getJson<AdminPage<PostRow>>(
      `/api/admin/community/posts${adminQuery({ page, ...f })}`,
    ),
  post: (postId: number) =>
    getJson<PostRow>(`/api/admin/community/posts/${postId}`),
  opinions: (postId: number, page: number) =>
    getJson<AdminPage<OpinionRow>>(
      `/api/admin/community/posts/${postId}/opinions?page=${page}`,
    ),
  insights: (postId: number) =>
    getJson<PostInsights>(`/api/admin/community/posts/${postId}/insights`),
  launches: (page: number) =>
    getJson<AdminPage<LaunchResult>>(
      `/api/admin/community/launches?page=${page}`,
    ),
  aiSettings: () => getJson<AiAdminSettings>("/api/admin/ai/settings"),
  setAiLimits: (limits: AiLimits) =>
    putJson<AiAdminSettings>("/api/admin/ai/settings", limits),
  setAiAccess: (enabled: boolean, allowlistOnly: boolean) =>
    putJson<AiAdminSettings>("/api/admin/ai/access", {
      enabled,
      allowlistOnly,
    }),
  allowAiUser: (username: string) =>
    postJson<AiAdminSettings>("/api/admin/ai/allowed-users", { username }),
  revokeAiUser: (userId: string) =>
    deleteJson<AiAdminSettings>(`/api/admin/ai/allowed-users/${userId}`),
  communitySettings: () =>
    getJson<{ opinionsDisabled: boolean }>("/api/admin/community/settings"),
  setGlobalOpinions: (disabled: boolean) =>
    putJson<null>("/api/admin/community/settings/opinions-disabled", {
      disabled,
    }),
  setPostOpinions: (postId: number, disabled: boolean) =>
    putJson<null>(`/api/admin/community/posts/${postId}/opinions-disabled`, {
      disabled,
    }),
  hideOpinion: (id: number, hidden: boolean, reason: string) =>
    putJson<null>(`/api/admin/community/opinions/${id}/hidden`, {
      hidden,
      reason,
    }),
  deleteOpinion: (id: number, reason: string) =>
    postJson<null>(`/api/admin/community/opinions/${id}/delete`, { reason }),
  setSuggestionStatus: (postId: number, status: SuggestionStatus) =>
    putJson<null>(`/api/admin/community/suggestions/${postId}/status`, {
      status,
    }),
  answerSuggestion: (postId: number, content: string) =>
    putJson<null>(`/api/admin/community/suggestions/${postId}/answer`, {
      content,
    }),

  // 문의(비공개 문의·이의 제기)
  inquiries: (status: string | undefined, page: number) =>
    getJson<InquirySummary[]>(
      `/api/admin/inquiries${adminQuery({ status, page })}`,
    ),
  inquiry: (id: string) =>
    getJson<InquiryDetail>(`/api/admin/inquiries/${enc(id)}`),
  startInquiry: (id: string) =>
    postJson<null>(`/api/admin/inquiries/${enc(id)}/start`),
  answerInquiry: (id: string, content: string) =>
    postJson<null>(`/api/admin/inquiries/${enc(id)}/answer`, { content }),
  /** 비공개 첨부는 인증된 요청으로만 받는다. 공개 이미지 주소를 쓰지 않는다 */
  inquiryAttachment: (inquiryId: string, attachmentId: string) =>
    getBlobUrl(
      `/api/admin/inquiries/${enc(inquiryId)}/attachments/${enc(attachmentId)}`,
    ),

  // 카테고리·태그(조회만)
  categories: () =>
    getJson<{ categories: CategoryCount[]; totalServices: number }>(
      "/api/admin/taxonomy/categories",
    ),
  tags: (page: number, q?: string) =>
    getJson<AdminPage<TagCount>>(
      `/api/admin/taxonomy/tags${adminQuery({ page, q })}`,
    ),
  tagServices: (id: number, page: number) =>
    getJson<AdminPage<AssetRef>>(
      `/api/admin/taxonomy/tags/${id}/services?page=${page}`,
    ),

  // 캠페인
  campaigns: (f: { campaignId?: number; ownerId?: string; limit?: number }) =>
    getJson<AdminCampaign[]>(`/api/admin/campaigns${adminQuery(f)}`),
  disableCampaign: (id: number, reason: string) =>
    postJson<AdminCampaign>(`/api/admin/campaigns/${id}/disable`, { reason }),
  enableCampaign: (id: number) =>
    postJson<AdminCampaign>(`/api/admin/campaigns/${id}/enable`),
  disableCampaignQr: (id: number, reason: string) =>
    postJson<AdminCampaign>(`/api/admin/campaigns/${id}/qr/disable`, {
      reason,
    }),
  enableCampaignQr: (id: number) =>
    postJson<AdminCampaign>(`/api/admin/campaigns/${id}/qr/enable`),

  // 공지
  notices: (page: number) =>
    getJson<AdminPage<AdminNotice>>(`/api/admin/notices?page=${page}`),
  createNotice: (input: NoticeInput) =>
    postJson<AdminNotice>("/api/admin/notices", input),
  updateNotice: (
    id: number,
    input: { kind: NoticeKind; title: string; body: string },
  ) => putJson<AdminNotice>(`/api/admin/notices/${id}`, input),
  pinNotice: (id: number, pinned: boolean) =>
    putJson<AdminNotice>(`/api/admin/notices/${id}/pin`, { pinned }),
  deleteNotice: (id: number, reason: string) =>
    postJson<null>(`/api/admin/notices/${id}/delete`, { reason }),
};
