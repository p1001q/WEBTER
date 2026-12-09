/** Synthetic local fixture only. Never connects to an actual WEBTER backend. */
export const fixtureService = {
  id: "123",
  name: "SYNTHETIC_PRIVATE_TITLE",
  tagline: "브라우저 시험용 가상 서비스",
  description: "시험용 본문",
  url: "https://fixture-service.example.test/?token=SYNTHETIC",
  githubUrl: "https://github.com/example/fixture",
  owner: {
    id: "fixture-owner",
    username: "fixture_owner",
    nickname: "가상 제작자",
  },
  team: null,
  viewer: null,
  createdAt: "2026-12-01T00:00:00Z",
  categories: ["TOOLS"],
  tags: [],
  projectType: "SIDE",
  devices: ["PC", "MOBILE"],
  priceType: "FREE",
  languages: ["KO"],
  availability: "AVAILABLE",
  unavailableReason: null,
  visibility: "PUBLIC",
  hiddenReason: null,
  iconUrl: null,
  thumbnailUrl: null,
  previewRatio: "LANDSCAPE",
  previewFit: "CONTAIN",
  previewImages: [],
  allowGuestReviews: true,
  allowAnonymousReviews: false,
  allowAnonymousComments: false,
  views: 10,
  clicks: 4,
  likes: 0,
  saves: 0,
  reviews: { up: 0, down: 0, none: 0 },
  scores: { threeDays: 4, week: 4, month: 4 },
  versions: [],
};
export const pageOf = (items) => ({
  items,
  page: 0,
  size: 20,
  total: items.length,
});
export const envelope = (data) => ({
  success: true,
  code: "OK",
  message: "",
  data,
});
export function fixtureData(path) {
  if (path === "/api/services/category-counts")
    return { total: 1, byCategory: { TOOLS: 1 } };
  if (path === "/api/services") return pageOf([fixtureService]);
  if (path === "/api/services/123") return fixtureService;
  if (path.endsWith("/reactions")) return { liked: false, saved: false };
  if (path.endsWith("/my-review")) return null;
  if (path.endsWith("/reviews") || path.endsWith("/comments"))
    return { items: [], nextCursor: null };
  if (path.includes("collections") || path.endsWith("/search"))
    return pageOf([]);
  if (path.endsWith("/teams")) return [];
  return [];
}
