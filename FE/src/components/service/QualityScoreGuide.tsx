"use client";

import { useState } from "react";
import type {
  QualityDetails,
  QualityDevice,
  QualityScores,
} from "@/api/real/qualityApi";
import { LighthouseReport } from "./LighthouseReport";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import {
  GRADE_TEXT,
  SCORE_GUIDE,
  buildQualityPrompt,
  scoreGrade,
} from "@/domain/qualityGuide";
import { cx } from "@/lib/cx";

const INK = {
  good: "text-price-free",
  fair: "text-gold-deep",
  bad: "text-wine",
} as const;

/** 네 점수와 각 점수의 뜻, 그리고 내 AI에 붙여 넣어 점검받는 고정 프롬프트 */
export function QualityScoreGuide({
  url,
  device,
  scores,
  measuredAt,
  metrics,
}: {
  url: string;
  device: QualityDevice;
  scores: QualityScores;
  measuredAt: string;
  /** 있으면 Lighthouse 와 같은 원형 점수·측정 항목을 먼저 보여 준다 */
  metrics?: QualityDetails["metrics"];
}) {
  const [copied, setCopied] = useState(false);
  const prompt = buildQualityPrompt({ url, device, scores, measuredAt });
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(prompt);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // 복사가 막혀 있으면 아래 글을 직접 선택해 복사하면 된다
    }
  };
  return (
    <div className="grid gap-4" data-component="quality-guide">
      {metrics && <LighthouseReport scores={scores} metrics={metrics} />}
      <ul className="m-0 grid list-none grid-cols-2 gap-3 p-0 @max-[560px]/app:grid-cols-1">
        {SCORE_GUIDE.map((g) => {
          const v = scores[g.key];
          const grade = scoreGrade(v);
          return (
            <li key={g.key} className={cx(boxClass, "grid gap-1 p-4")}>
              <div className="flex items-baseline justify-between gap-2">
                <b className="text-14">{g.label}</b>
                <span
                  className={cx(
                    "text-26 font-extrabold tabular-nums",
                    grade ? INK[grade] : "text-text-3",
                  )}
                >
                  {v == null ? "-" : v}
                </span>
              </div>
              <span
                className={cx(
                  "text-12 font-semibold",
                  grade ? INK[grade] : "text-muted",
                )}
              >
                {grade ? GRADE_TEXT[grade] : "측정하지 못했어요"}
              </span>
              <p className="m-0 text-13 leading-[1.55] text-text-2">
                {g.meaning}
              </p>
              <p className="m-0 text-12 leading-[1.5] text-muted">{g.low}</p>
            </li>
          );
        })}
      </ul>
      <p className="m-0 text-12 text-muted">
        90점 이상이면 좋아요, 50~89점은 개선이 필요해요, 50점 미만이면 많이
        부족해요.
      </p>
      <div className={cx(boxClass, "grid gap-2 p-4")}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <b className="text-14">내 AI에게 점검받기</b>
          <Button size="sm" variant="ghost" onClick={() => void copy()}>
            {copied ? "복사했어요" : "프롬프트 복사"}
          </Button>
        </div>
        <p className="m-0 text-12 text-muted">
          아래 글을 ChatGPT·Claude·Gemini 같은 AI에 붙여 넣으면, 점수가 낮은
          이유와 고치는 방법을 점검해 줘요. 점수와 주소만 담겨 있어요.
        </p>
        <textarea
          readOnly
          value={prompt}
          aria-label="점검 프롬프트"
          className="min-h-[170px] w-full resize-y rounded-md border border-border bg-field p-3 font-mono text-12 leading-[1.6] text-text-2 outline-none"
          onFocus={(e) => e.currentTarget.select()}
        />
      </div>
    </div>
  );
}
