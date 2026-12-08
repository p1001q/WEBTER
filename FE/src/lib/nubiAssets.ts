// 파일 내용의 해시를 경로에 넣어 브라우저 캐시와 자산 교체를 함께 관리한다.
export const NUBI_ASSETS = {
  empty: {
    motion: "/nubi/empty.0afb4a89c8.webp",
    still: "/nubi/empty.0afb4a89c8.still.webp",
  },
  /** 아직 올라온 글·서비스·데이터가 없는 상태(오류가 아니다) */
  flop: {
    motion: "/nubi/not-found-flop.ae6a0cd8b7.webp",
    still: "/nubi/not-found-flop.ae6a0cd8b7.still.webp",
  },
  notFound: {
    motion: "/nubi/not-found.8edf5f608f.webp",
    still: "/nubi/not-found.8edf5f608f.still.webp",
  },
  error: {
    motion: "/nubi/error.499847d58e.webp",
    still: "/nubi/error.499847d58e.still.webp",
  },
  restricted: {
    motion: "/nubi/restricted.588884362f.webp",
    still: "/nubi/restricted.588884362f.still.webp",
  },
  maintenance: {
    motion: "/nubi/maintenance.bb65b0c52b.webp",
    still: "/nubi/maintenance.bb65b0c52b.still.webp",
  },
} as const;

export type NubiVariant = keyof typeof NUBI_ASSETS;
