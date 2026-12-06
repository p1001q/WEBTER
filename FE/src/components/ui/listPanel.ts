/** 리뷰·댓글·회고 목록의 공통 틀. 게시물이 많아도 상세 페이지 전체가 길어지지 않게 목록만 안에서 스크롤한다 */
export const listScrollClass =
  "max-h-[560px] overflow-y-auto overscroll-contain pr-1";

/** 리뷰·댓글·회고가 하나도 없을 때의 빈 상태. 세 탭 모두 같은 세로 공간을 쓴다 */
export const emptyPanelClass =
  "m-0 flex min-h-[101px] flex-col items-center justify-center gap-2 text-center text-14 text-muted";
