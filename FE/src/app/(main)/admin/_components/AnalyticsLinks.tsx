import { buttonClass } from "@/components/ui/Button";

const tools = [
  {
    name: "Google Analytics",
    description: "방문·유입 경로·이용 행동 통계",
    url: "https://analytics.google.com/",
  },
  {
    name: "Microsoft Clarity",
    description: "클릭·스크롤 히트맵과 이용 흐름",
    url: "https://clarity.microsoft.com/",
  },
  {
    name: "Google Search Console",
    description: "구글 검색 노출·클릭과 색인 상태",
    url: "https://search.google.com/search-console/",
  },
];

export function AnalyticsLinks() {
  return (
    <section
      aria-labelledby="analytics-tools-title"
      className="rounded-lg border border-border bg-card p-5"
    >
      <h2 id="analytics-tools-title" className="m-0 text-18 font-extrabold">
        운영 분석
      </h2>
      <p className="mt-2 mb-4 text-14 text-muted">
        각 도구에서 WEBTER 프로젝트를 선택해 확인하세요. 접근 권한이 있는
        계정으로 로그인해야 해요.
      </p>
      <ul className="m-0 grid list-none gap-4 p-0 sm:grid-cols-3">
        {tools.map((tool) => (
          <li key={tool.name} className="flex flex-col items-start gap-2">
            <a
              href={tool.url}
              target="_blank"
              rel="noopener noreferrer"
              className={buttonClass({ variant: "ghost" })}
            >
              {tool.name}
              <span className="sr-only"> (새 탭)</span>
            </a>
            <span className="text-13 text-muted">{tool.description}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
