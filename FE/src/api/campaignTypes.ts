/* 캠페인·단축 링크 API 계약(P1-4)의 값 모양. */

export type CampaignChannel =
  "SNS" | "COMMUNITY" | "MESSENGER" | "OFFLINE" | "OTHER";

export const CAMPAIGN_CHANNELS: { value: CampaignChannel; label: string }[] = [
  { value: "SNS", label: "SNS" },
  { value: "COMMUNITY", label: "커뮤니티" },
  { value: "MESSENGER", label: "메신저" },
  { value: "OFFLINE", label: "오프라인" },
  { value: "OTHER", label: "기타" },
];

/** 신규 귀속 중 / 제작자가 끔 / 종료(되돌릴 수 없음) / 운영 정책으로 비활성(제작자가 켤 수 없음) */
export type CampaignStatus = "ACTIVE" | "INACTIVE" | "ENDED" | "ADMIN_DISABLED";

export type QrStatus = CampaignStatus | "EXPIRED";

export const CAMPAIGN_NAME_MAX = 50;

export interface CampaignLink {
  code: string;
  /** WEBTER 기준 상대 경로(`/c/코드`). 화면이 자기 origin 을 붙인다 */
  path: string;
}

export interface CampaignQr extends CampaignLink {
  status: QrStatus;
  active: boolean;
  /** 선택 만료 시각. 없으면 무기한 */
  expiresAt: string | null;
  adminDisabled: boolean;
}

export interface Campaign {
  id: number;
  targetType: "SERVICE" | "COLLECTION";
  targetId: string;
  name: string;
  channel: CampaignChannel;
  status: CampaignStatus;
  endsAt: string | null;
  endedAt: string | null;
  createdAt: string;
  link: CampaignLink;
  qr: CampaignQr;
}

export interface CampaignInput {
  targetType: "SERVICE" | "COLLECTION";
  targetId: string;
  name: string;
  channel: CampaignChannel;
  endsAt?: string | null;
}

export interface Figure {
  status: string;
  value: number | null;
  reason: string | null;
}

export interface Rate {
  status: string;
  numerator: number | null;
  denominator: number | null;
  rate: number | null;
}

export interface CampaignPathMetrics {
  inflowEvents: Figure;
  inflowSessions: Figure;
  visitors: Figure;
  launches: Figure;
  reactions: Figure;
  conversion: Rate;
}

/**
 * 캠페인 성과. 선택 동의한 세션의 상세 분석만으로 계산하며 전체 공식 성과에 더하지 않는다.
 * qr 경로는 "QR 코드 주소로 접속한 수"이지 카메라 스캔 수가 아니고, launches 는 이용하기 클릭이지 외부 서비스 접속 성공이 아니다.
 */
export interface CampaignMetrics {
  campaignId: number;
  targetType: "SERVICE" | "COLLECTION";
  targetId: string;
  from: string;
  to: string;
  /** RAW 원본 계산, ROLLUP 일별 가산 집계(중복 제거 지표 없음), NONE 수집하지 않은 기간 */
  source: "RAW" | "ROLLUP" | "NONE";
  total: CampaignPathMetrics;
  paths: { link: CampaignPathMetrics; qr: CampaignPathMetrics };
}

export type ResolutionStatus =
  "OK" | "ENDED" | "INACTIVE" | "EXPIRED" | "UNAVAILABLE";

export interface Resolution {
  status: ResolutionStatus;
  path: string | null;
}
