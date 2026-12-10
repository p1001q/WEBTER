"use client";

import { useId, useState } from "react";
import { toApiError } from "@/api/errors";
import {
  qualityApi,
  type QualityDevice,
  type QualityReport,
} from "@/api/real/qualityApi";
import { QualityScoreGuide } from "@/components/service/QualityScoreGuide";
import { Button } from "@/components/ui/Button";
import { ProgressButton } from "@/components/ui/ProgressButton";
import { useFakeProgress } from "@/lib/useFakeProgress";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";

/**
 * Launch Check: 등록하기 전에 서비스 주소의 성능·접근성·권장사항·SEO 점수를 Google PageSpeed Insights로 확인한다.
 * 선택 기능이며 점수와 상관없이 등록할 수 있다. 측정하지 못한 점수는 0점이 아니라 "-"로 보인다.
 */
export function LaunchCheckModal({
  url,
  onClose,
}: {
  url: string;
  onClose: () => void;
}) {
  const hid = useId();
  const [device, setDevice] = useState<QualityDevice>("MOBILE");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [report, setReport] = useState<QualityReport | null>(null);
  const pct = useFakeProgress(busy, 35_000);
  const run = async (force: boolean) => {
    setBusy(true);
    setError("");
    try {
      setReport(await qualityApi.check(url, device, force));
    } catch (e) {
      setError(toApiError(e).message);
    } finally {
      setBusy(false);
    }
  };
  const shown = report && report.device === device ? report : null;
  return (
    <Modal onClose={onClose} labelledBy={hid} width={720}>
      <h3 id={hid}>Launch Check</h3>
      <div className="grid gap-4">
        <p className="m-0">
          등록하기 전에 서비스 주소의 품질을 Google PageSpeed Insights로
          확인해요. 선택 기능이라 점수와 상관없이 등록할 수 있어요.
        </p>
        <p className="m-0 rounded-md bg-field px-3.5 py-2.5 font-mono text-13 break-all">
          {url}
        </p>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <SegmentedControl<QualityDevice>
            label="측정 기기"
            value={device}
            onChange={(d) => {
              setDevice(d);
              setError("");
            }}
            options={[
              ["MOBILE", "모바일"],
              ["DESKTOP", "데스크톱"],
            ]}
          />
          <ProgressButton
            busy={busy}
            pct={pct}
            idle={shown ? "다시 측정" : "측정하기"}
            running="측정 중"
            onClick={() => void run(!!shown)}
          />
        </div>
        {error && (
          <Note tone="wine" role="alert">
            {error}
          </Note>
        )}
        {shown?.scores && shown.details ? (
          <>
            <p className="m-0 text-12 text-muted">
              {shown.cached
                ? "24시간 안에 측정한 결과예요."
                : "방금 측정한 결과예요."}{" "}
              {new Date(shown.measuredAt).toLocaleString("ko-KR")} ·{" "}
              {shown.device === "MOBILE" ? "모바일" : "데스크톱"} 기준
            </p>
            <QualityScoreGuide
              url={shown.url}
              device={shown.device}
              scores={shown.scores}
              metrics={shown.details.metrics}
              measuredAt={shown.measuredAt}
            />
          </>
        ) : (
          !busy &&
          !error && (
            <p className="m-0 text-13 text-muted">
              아직 측정하지 않았어요. 점수는 측정한 뒤에 보여요.
            </p>
          )
        )}
        <div className="flex justify-end">
          <Button variant="ghost" onClick={onClose}>
            닫기
          </Button>
        </div>
      </div>
    </Modal>
  );
}
