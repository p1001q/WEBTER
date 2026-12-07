// 파일 내용의 해시를 경로에 넣어 브라우저 캐시와 자산 교체를 함께 관리한다.
export const NUBI_ASSETS = {
  empty: {
    motion: "/nubi/empty.0afb4a89c8.webp",
    still: "/nubi/empty.0afb4a89c8.still.webp",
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
    motion: "/nubi/restricted.12e370a167.webp",
    still: "/nubi/restricted.12e370a167.still.webp",
  },
  maintenance: {
    motion: "/nubi/maintenance.bb65b0c52b.webp",
    still: "/nubi/maintenance.bb65b0c52b.still.webp",
  },
} as const;

export type NubiVariant = keyof typeof NUBI_ASSETS;
