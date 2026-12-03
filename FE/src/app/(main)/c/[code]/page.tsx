import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import Link from "next/link";
import { redirect } from "next/navigation";
import { resolveShortLink } from "@/api/real/shortLink";
import type { ResolutionStatus } from "@/api/campaignTypes";
import { realAuth } from "@/api/auth/config";
import { buttonClass } from "@/components/ui/Button";

export const metadata: Metadata = {
  ...noindexMetadata("WEBTER 주소"),
  robots: { index: false, follow: false },
};

// 상태(활성·만료·종료·공개 여부)는 요청마다 서버가 다시 확인한다
export const dynamic = "force-dynamic";

const NOTICE: Record<Exclude<ResolutionStatus, "OK">, [string, string]> = {
  ENDED: [
    "종료된 캠페인 주소예요",
    "이 홍보 캠페인은 종료되어 더 이상 이 주소로 연결되지 않아요.",
  ],
  INACTIVE: [
    "지금은 사용할 수 없는 주소예요",
    "제작자가 이 주소를 잠시 꺼 두었어요. 나중에 다시 열릴 수 있어요.",
  ],
  EXPIRED: [
    "만료된 QR 코드가에요",
    "이 QR 코드의 사용 기간이 끝났어요. 제작자에게 새 주소를 요청해 주세요.",
  ],
  UNAVAILABLE: [
    "열 수 없는 주소예요",
    "주소가 올바르지 않거나, 연결된 대상을 지금은 볼 수 없어요.",
  ],
};

/** 단축·캠페인 주소. 서버가 해석한 WEBTER 내부 경로로만 이동하고, 그 밖에는 안내 화면을 보여 준다 */
export default async function ShortLinkPage({
  params,
}: {
  params: Promise<{ code: string }>;
}) {
  const { code } = await params;
  const resolved = realAuth
    ? await resolveShortLink(code)
    : { status: "UNAVAILABLE" as const, path: null };
  if (resolved.status === "OK" && resolved.path) redirect(resolved.path);
  const [title, body] =
    NOTICE[resolved.status === "OK" ? "UNAVAILABLE" : resolved.status];
  return (
    <main className="mx-auto flex max-w-[480px] flex-col items-center gap-4 px-6 py-24 text-center">
      <h1 className="m-0 text-22 font-bold">{title}</h1>
      <p className="m-0 text-14 text-muted">{body}</p>
      <Link
        href="/"
        className={buttonClass({ variant: "primary", size: "md" })}
      >
        WEBTER 홈으로
      </Link>
    </main>
  );
}
