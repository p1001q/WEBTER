import type { Service } from "@/api/types";
import { Gallery } from "@/components/service/Gallery";
import { ServiceIcon } from "@/components/service/ServiceIcon";
import { Button } from "@/components/ui/Button";
import { Icon, type IconName } from "@/components/ui/Icon";
import { CAT, OPTL } from "@/domain/options";
import { cx } from "@/lib/cx";
import { ServiceIntroduction } from "../[id]/_components/ServiceIntroduction";

const meta =
  "mr-3 inline-flex items-center gap-1 border-r border-border pr-3 last:border-r-0";

const STATS: [string, IconName][] = [
  ["조회 수", "eye"],
  ["이용하기 클릭 수", "click"],
  ["좋아요", "heart"],
  ["저장", "bookmark"],
];

/**
 * 등록 전 미리보기용 상세 화면. 실제 상세 화면과 같은 배치(상단 정보·수치·미리보기 이미지·소개)를 정적으로 그린다.
 * 서버 데이터·분석·버튼 동작을 쓰지 않고, 입력한 값과 브라우저에 있는 이미지만 쓰며 수치는 모두 0이다.
 */
export function DetailPreviewBody({ s }: { s: Service }) {
  return (
    <div className="pointer-events-none select-none" aria-hidden="false">
      <div className="grid grid-cols-[minmax(0,1fr)_260px] items-start gap-10 @max-[760px]/app:grid-cols-1 @max-[760px]/app:gap-6">
        <div className="flex min-w-0 flex-col gap-4">
          <div className="flex min-w-0 items-start gap-5">
            <ServiceIcon s={s} size={88} />
            <div className="flex min-w-0 flex-1 flex-col gap-2">
              <h1 className="m-0 text-[30px] leading-[1.2] font-extrabold tracking-[-0.03em] [overflow-wrap:anywhere]">
                {s.name || "서비스 이름"}
              </h1>
              <div className="flex flex-wrap gap-x-2 text-14 text-text-3">
                {s.cats.map((c) => (
                  <span key={c}>#{CAT[c].label}</span>
                ))}
              </div>
              <p className="m-0 text-16 text-pretty text-text-2">
                {s.tagline || "한 줄 소개가 여기에 표시돼요"}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap gap-y-1.5 text-13 text-text-3">
            {s.devices.length > 0 && (
              <span className={meta}>
                <b className="font-semibold text-ink">
                  {s.devices.map((d) => OPTL.devices[d]).join(" · ")}
                </b>
              </span>
            )}
            <span className={meta}>{OPTL.price[s.price]}</span>
            <span className={meta}>
              {s.team ? `팀 · ${s.team.name}` : "개인"}
            </span>
            <span className={meta}>{OPTL.type[s.type]}</span>
            {s.langs.length > 0 && (
              <span className={meta}>
                {s.langs.map((l) => OPTL.langs[l]).join(" · ")}
              </span>
            )}
          </div>
        </div>
        <div className="flex flex-col gap-2">
          <Button
            className="h-[48px]! w-full rounded-md! text-16!"
            tabIndex={-1}
          >
            이용하기 <Icon name="external" size={17} stroke={2} />
          </Button>
          <div className="grid grid-flow-col auto-cols-fr gap-1 text-text-3">
            {(["heart", "bookmark", "copy", "link"] as const).map((n) => (
              <span key={n} className="grid h-11 place-items-center">
                <Icon
                  name={n}
                  size={n === "heart" || n === "bookmark" ? 24 : 22}
                />
              </span>
            ))}
          </div>
        </div>
      </div>
      <Gallery s={s} />
      <div className="mt-6 grid grid-cols-4 border-y border-border @max-[560px]/app:grid-cols-2">
        {STATS.map(([label, icon], i) => (
          <div
            key={label}
            className={cx(
              "flex flex-col items-center gap-1 border-border px-2 py-4 text-center",
              i > 0 && "border-l",
            )}
          >
            <span className="text-18 font-extrabold tabular-nums">0</span>
            <span className="inline-flex items-center gap-1 text-12 text-muted">
              <Icon name={icon} size={13} />
              {label}
            </span>
          </div>
        ))}
      </div>
      <div className="mt-6">
        <ServiceIntroduction description={s.desc} tags={s.tags} />
      </div>
    </div>
  );
}
