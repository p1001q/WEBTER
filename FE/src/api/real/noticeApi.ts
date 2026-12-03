import type { NoticeKind } from "@/domain/admin";
import { getJson } from "../auth/http";

export interface NoticeSummary {
  id: number;
  kind: NoticeKind;
  title: string;
  pinned: boolean;
  createdAt: string;
}

export interface NoticeDetail extends NoticeSummary {
  body: string;
  updatedAt: string;
}

export interface NoticePage {
  items: NoticeSummary[];
  page: number;
  hasNext: boolean;
}

/** 공지사항 목록·상세. 비로그인도 읽는다 */
export const noticeApi = {
  list: (page: number) => getJson<NoticePage>(`/api/notices?page=${page}`),
  detail: (id: number | string) =>
    getJson<NoticeDetail>(`/api/notices/${encodeURIComponent(String(id))}`),
};
