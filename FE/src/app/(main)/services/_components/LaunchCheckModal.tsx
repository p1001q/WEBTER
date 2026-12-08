"use client";

import { useEffect, useId, useRef, useState } from "react";
import {
  aiApi,
  type LaunchCheckDevice,
  type LaunchCheckResult,
} from "@/api/real/aiApi";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";
import {
  DEVICE_LABEL,
  environmentLine,
  groupRecommendations,
  measuredAt,
  scoreRows,
  scoreTone,
  type ScoreTone,
} from "./launchCheckView";

const TONE_CLASS: Record<ScoreTone, string> = {
  good: "text-navy",
  mid: "text-butter-ink",
  bad: "text-wine",
  none: "text-muted",
};

/**
 * WEBTER Launch Check. 서비스 대표 주소 1개를 PageSpeed Insights(Lighthouse)로 측정하는 선택 기능이다.
 * 점수와 무관하게 등록할 수 있고, 결과는 저장하지 않으며(24시간 임시 캐시만) 점수가 품질·안전을 보증한다고 말하지 않는다.
 */
export function LaunchCheckModal({
  url,
  serviceId,
  remaining,
  onClose,
  onUsed,
}: {
  url: string;
  serviceId?: string;
  /** 오늘 남은 측정 횟수(모르면 undefined) */
  remaining?: number;
  onClose: () => void;
  /** 측정이 끝난 뒤(횟수가 바뀌었을 수 있다) 사용 현황을 다시 받게 한다 */
  onUsed: () => void;
}) {
  const hid = useId();
  const [device, setDevice] = useState<LaunchCheckDevice>("MOBILE");
  const [state, setState] = useState<
    | { kind: "idle" }
    | { kind: "running" }
    | { kind: "error"; message: string }
    | { kind: "done"; result: LaunchCheckResult }
  >({ kind: "idle" });
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);
  // 같은 요청을 겹쳐 보내지 않는다
  const busy = useRef(false);

  const run = async (force: boolean) => {
    if (busy.current) return;
    busy.current = true;
    setState({ kind: "running" });
    try {
      const result = await aiApi.launchCheck({ url, device, force, serviceId });
      if (alive.current) setState({ kind: "done", result });
    } catch (e) {
      const err = toApiError(e);
      if (alive.current)
        setState({
          kind: "error",
          message:
            err.kind === "rule"
              ? err.message
              : failureText("Launch Check를 실행하지", err),
        });
    } finally {
      busy.current = false;
      onUsed();
    }
  };

  const running = state.kind === "running";
  return (
    <Modal onClose={onClose} labelledBy={hid} width={640}>
      <h3 id={hid}>WEBTER Launch Check</h3>
      <p className="mb-4">
        서비스 대표 주소를 Google PageSpeed Insights(Lighthouse)로 측정해
        성능·접근성·권장사항·SEO 점수를 참고용으로 보여 줘요. 점수가 서비스의
        품질이나 안전을 보증하지 않고, 어떤 점수여도 서비스를 등록할 수 있어요.
      </p>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <SegmentedControl
          label="측정 환경"
          value={device}
          onChange={(next) => {
            setDevice(next);
            // 다른 환경으로 바꾸면 이전 환경의 결과는 치운다(결과와 선택이 어긋나 보이지 않게)
            setState((s) => (s.kind === "done" ? { kind: "idle" } : s));
          }}
          options={[
            ["MOBILE", DEVICE_LABEL.MOBILE],
            ["DESKTOP", DEVICE_LABEL.DESKTOP],
          ]}
        />
        <Button onClick={() => run(false)} disabled={running}>
          {running
            ? "측정 중"
            : state.kind === "done"
              ? "이 환경으로 다시 확인"
              : "측정하기"}
        </Button>
        {remaining !== undefined && (
          <span className="text-13 text-muted">
            오늘 {remaining}회 남음 · 같은 조건의 24시간 이내 결과는 횟수를 쓰지
            않아요
          </span>
        )}
      </div>
      <p className="m-0 mb-4 font-mono text-12 break-all text-muted">{url}</p>
      {running && (
        <Note role="status">
          <Icon name="info" size={16} />
          측정 중이에요. 보통 10~40초 걸리고 최대 1분까지 걸릴 수 있어요.
        </Note>
      )}
      {state.kind === "error" && (
        <div className="grid gap-2">
          <FieldMessage state="err">{state.message}</FieldMessage>
          <p className="m-0 text-13 text-muted">
            측정이 실패해도 서비스 등록은 그대로 할 수 있어요. 잠시 뒤 다시
            시도해 보세요.
          </p>
        </div>
      )}
      {state.kind === "done" && (
        <Report result={state.result} onForce={() => run(true)} />
      )}
    </Modal>
  );
}

function Report({
  result,
  onForce,
}: {
  result: LaunchCheckResult;
  onForce: () => void;
}) {
  const groups = groupRecommendations(result.recommendations);
  return (
    <div className="grid gap-4" data-component="launch-check-result">
      {result.cached && (
        <Note>
          <Icon name="info" size={16} />
          24시간 이내에 측정한 같은 조건의 결과예요
          {result.cachedAt ? ` (${measuredAt(result.cachedAt)} 저장)` : ""}.
          <button
            type="button"
            className="ml-auto font-semibold text-navy underline underline-offset-2"
            onClick={onForce}
          >
            강제 재검사 (횟수 차감)
          </button>
        </Note>
      )}
      <div
        className={cx(
          boxClass,
          "grid grid-cols-4 divide-x divide-border @max-[560px]/app:grid-cols-2 @max-[560px]/app:divide-x-0",
        )}
      >
        {scoreRows(result.scores).map(([key, label, score]) => (
          <div key={key} className="flex flex-col gap-1 px-4 py-3">
            <span className="text-12 text-muted">{label}</span>
            <b
              className={cx(
                "font-mono text-[28px] leading-none",
                TONE_CLASS[scoreTone(score)],
              )}
            >
              {score ?? "-"}
            </b>
          </div>
        ))}
      </div>
      {result.metrics.length > 0 && (
        <section aria-label="주요 측정 지표">
          <h4 className="m-0 mb-2 text-14 font-bold">주요 측정 지표</h4>
          <dl className="m-0 grid grid-cols-3 gap-x-4 gap-y-2 text-13 @max-[560px]/app:grid-cols-2">
            {result.metrics.map((m) => (
              <div key={m.id} className="flex flex-col">
                <dt className="text-12 text-muted">{m.label}</dt>
                <dd
                  className={cx(
                    "m-0 font-mono",
                    TONE_CLASS[scoreTone(m.score)],
                  )}
                >
                  {m.value || "-"}
                </dd>
              </div>
            ))}
          </dl>
        </section>
      )}
      {groups.length > 0 && (
        <section aria-label="Google 권장사항">
          <h4 className="m-0 mb-2 text-14 font-bold">Google 권장사항</h4>
          <div className="grid gap-3">
            {groups.map((g) => (
              <div key={g.category}>
                <p className="m-0 mb-1 text-12 font-bold text-muted">
                  {g.label}
                </p>
                <ul className="m-0 grid list-none gap-1 p-0 text-13">
                  {g.items.map((item) => (
                    <li key={item.id} className="flex gap-2">
                      <span aria-hidden className="text-muted">
                        ·
                      </span>
                      <span>
                        {item.title}
                        {item.value && (
                          <span className="text-muted"> — {item.value}</span>
                        )}
                      </span>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </section>
      )}
      <p className="m-0 text-12 leading-[1.6] text-muted">
        측정 환경: {environmentLine(result)} · 측정 시각:{" "}
        {measuredAt(result.fetchedAt) || "-"} · 출처: {result.source} ·{" "}
        <a
          href={result.detailUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="font-semibold text-navy underline underline-offset-2"
        >
          PageSpeed Insights에서 자세히 보기
        </a>
        . 같은 주소도 측정할 때마다 점수가 달라질 수 있어요.
      </p>
      <div className="rounded-md bg-field px-4 py-3 text-13 leading-[1.6] text-text-2">
        <b className="text-ink">등록한 뒤 WEBTER에서 할 수 있는 일</b>
        <br />
        서비스 홍보(캠페인·QR), 리뷰·피드백 받기, 이용 분석, 검색에 보이는
        서비스 상세 페이지 정보를 WEBTER에서 이용할 수 있어요.{" "}
        <RouteLink
          to="manage"
          className="font-semibold text-navy underline underline-offset-2"
        >
          내 서비스 관리
        </RouteLink>
        에서 확인해 보세요. WEBTER가 서비스 자체의 점수를 대신 개선해 주지는
        않아요.
      </div>
    </div>
  );
}
