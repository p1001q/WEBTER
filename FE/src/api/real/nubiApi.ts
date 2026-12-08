import { realAuth } from "../auth/config";
import { getJson, postJson } from "../auth/http";
import { ApiError } from "../errors";
import type { NubiApi, NubiChatRequest } from "@/lib/nubi/store";

interface StatusDto {
  available: boolean;
  dailyLimit: number;
  remaining: number;
}
interface ReplyDto {
  reply: string;
  remaining: number;
}

const MOCK_REPLIES = [
  "WEBTER는 직접 만든 웹 서비스를 올리고 리뷰를 받는 곳이에요. 상단의 등록 버튼으로 시작해 보세요.",
  "서비스 카드를 눌러 상세를 보고 추천, 리뷰, 저장을 남길 수 있어요.",
  "궁금한 점은 이용 안내 페이지에서도 확인할 수 있어요.",
];

/** 서버가 없을 때(목업)는 정해진 안내로 답해 화면만 확인할 수 있게 한다. */
export const nubiApi: NubiApi = {
  async status() {
    if (!realAuth) return { available: true, remaining: 20 };
    const d = await getJson<StatusDto>("/api/nubi/status");
    return { available: d.available, remaining: d.remaining };
  },
  async chat(request: NubiChatRequest) {
    if (!realAuth) {
      await new Promise((r) => setTimeout(r, 700));
      return {
        reply: MOCK_REPLIES[request.message.length % MOCK_REPLIES.length],
        remaining: 19,
      };
    }
    const d = await postJson<ReplyDto>("/api/nubi/chat", {
      message: request.message,
      history: request.history,
      angry: request.angry,
    });
    return { reply: d.reply, remaining: d.remaining };
  },
};

/** 오류를 누비가 말할 짧은 안내로 바꾼다. 서버가 정한 한도·중단 안내는 그대로 보여 주고 다시 시도하지 않게 한다. */
export function explainNubiError(error: unknown): {
  text: string;
  retryable: boolean;
} {
  if (error instanceof ApiError) {
    // 서버가 정한 한도·중단·사용 불가 안내는 그대로 보이고, 일시적인 실패(생성 실패·요청 많음)만 다시 시도하게 한다
    if (error.code?.startsWith("NUBI_"))
      return {
        text: error.message,
        retryable: error.code === "NUBI_502_01" || error.code === "NUBI_429_03",
      };
    if (error.kind === "auth")
      return {
        text: "로그인이 풀렸어요. 다시 로그인해 주세요.",
        retryable: false,
      };
  }
  return {
    text: "연결이 원활하지 않아요. 잠시 뒤 다시 시도해 주세요.",
    retryable: true,
  };
}
