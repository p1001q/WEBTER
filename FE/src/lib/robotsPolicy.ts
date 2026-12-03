/**
 * 로그인·권한이 필요한 화면, 추적 주소, 작성·수정 화면. 크롤링하지 않는다.
 * robots.txt 는 보안 수단이 아니다. 이 화면들의 데이터는 서버 권한으로 보호하며, 여기서는 불필요한 크롤링만 줄인다.
 * 공개되지만 색인하지 않는 페이지(소통터·검색·랜덤 발견 등)는 검색봇이 noindex 를 읽어야 하므로 여기서 막지 않는다.
 */
export const BLOCKED_PATHS = [
  "/analytics",
  "/c/",
  "/admin",
  "/mypage",
  "/manage",
  "/notifications",
  "/login",
  "/onboarding",
  "/teams/new",
  "/teams/join",
  "/teams/*/manage",
  "/collections/new",
  "/collections/mine",
  "/collections/*/edit",
  "/services/new",
  "/services/*/edit",
  "/services/*/registered",
  "/support",
  "/sanction",
  "/community/new",
  "/community/*/edit",
];

/**
 * 공개 페이지를 허용하는 검색 크롤러(일반 검색 + AI 검색).
 * 봇별 그룹은 `*` 그룹의 제한을 이어받지 않으므로 같은 Disallow 를 봇마다 명시한다.
 * OAI-SearchBot(ChatGPT 검색)·PerplexityBot·Claude-SearchBot 은 검색용 크롤러다.
 */
export const SEARCH_BOTS = [
  "Googlebot",
  "Bingbot",
  "Yeti",
  "OAI-SearchBot",
  "PerplexityBot",
  "Claude-SearchBot",
];

/**
 * 학습 전용으로 식별되는 크롤러(공식 문서 확인: GPTBot=OpenAI 모델 학습, ClaudeBot=Anthropic 모델 학습).
 * Google-Extended 는 별도 UA 가 아닌 제어 토큰이고 학습과 Gemini grounding 을 함께 다루므로 학습 전용으로 단정하지 않고 여기에 넣지 않는다.
 * robots.txt 로 모든 AI 학습을 막을 수 있다는 뜻이 아니다.
 */
export const TRAINING_BOTS = ["GPTBot", "ClaudeBot"];
