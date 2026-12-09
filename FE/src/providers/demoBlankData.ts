import type { Service } from "@/api/types";
import { gradeOf } from "@/domain/review";
import type { WtData } from "./slices";

const blankService = (s: Service): Service => ({
  ...s,
  views: 0,
  clicks: 0,
  likes: 0,
  saves: 0,
  rv: { up: 0, down: 0, none: 0 },
  sc: [0, 0, 0, 0],
  versions: [],
});

/**
 * 시연 리모콘의 "싹 비움". 서비스 이름·사진·설명 같은 소개는 그대로 두고,
 * 조회·좋아요·저장·리뷰·댓글·새소식 같은 반응 데이터만 이 화면에서 비운다(서버 데이터는 바뀌지 않는다).
 */
export function blankedData(data: WtData): WtData {
  const services = data.services.map(blankService);
  const empty = {
    up: 0,
    down: 0,
    none: 0,
    total: 0,
    visible: 0,
    ...gradeOf(0, 0),
  };
  return {
    ...data,
    services,
    reviews: [],
    comments: [],
    likes: new Set(),
    saves: new Set(),
    svc: (id) => services.find((s) => s.id === id),
    agg: () => empty,
    myVote: () => null,
    myReview: () => undefined,
  } as WtData;
}
