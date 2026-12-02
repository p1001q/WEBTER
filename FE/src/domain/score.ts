import type { Service } from "@/api/types";
import { POLICY } from "./policy";

export type ScorePeriod = "d3" | "d" | "w" | "m" | "all";
/** 인기 점수 — R-METRIC (점수 자체는 UI에 노출하지 않음) */
export const scoreAll = (s: Service) =>
  s.clicks * POLICY.scoreWeights.click +
  s.rv.up * POLICY.scoreWeights.recommend +
  s.saves * POLICY.scoreWeights.save;
export const scoreOf = (s: Service, period: ScorePeriod) =>
  period === "d3"
    ? s.sc[0]
    : period === "d"
      ? s.sc[3]
      : period === "w"
        ? s.sc[1]
        : period === "m"
          ? s.sc[2]
          : scoreAll(s);
