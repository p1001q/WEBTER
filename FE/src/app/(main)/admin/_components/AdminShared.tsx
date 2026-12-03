"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import { LoginGate, Restricted } from "@/components/layout/Restricted";
import {
  auditActionName,
  auditTargetName,
  VISIBILITY_LABEL,
} from "@/domain/admin";
import { REPORT_REASON_LABELS, type ReportReason } from "@/domain/report";

export const decisionLabels = {
  RESTORE: "복구",
  HIDE: "최종 비공개",
  DELETE: "삭제",
  DISMISS: "기각",
};

export const sanctionLabels = {
  WARNING: "경고",
  REGISTRATION_RESTRICTED: "서비스 등록 제한",
  SUSPENDED: "계정 이용 제한",
};

export const visibilityLabels = VISIBILITY_LABEL;

export const actionName = auditActionName;

/** 대상 이름. 신고 대상 외에 공지·캠페인·문의 같은 운영 대상도 같은 형식으로 보인다 */
export const targetName = ({
  targetType,
  targetId,
}: {
  targetType: string;
  targetId: string;
}) => `${auditTargetName(targetType)} · ${targetId}`;

export const reasonName = (reason: string) =>
  Object.hasOwn(REPORT_REASON_LABELS, reason)
    ? REPORT_REASON_LABELS[reason as ReportReason]
    : reason;

export const dateTime = (value: string) =>
  new Date(value).toLocaleString("ko-KR");

export function AdminDenied() {
  return (
    <Restricted
      title="운영진만 접근할 수 있어요"
      desc="운영진 권한이 있는 계정으로 로그인해 주세요."
    />
  );
}

/**
 * 운영진 화면의 조회 틀. 조건이 바뀌면 부모가 `key` 를 바꿔 다시 마운트한다.
 * 최신 `load` 는 ref 로 읽으므로 부모가 다시 그려져도(입력 중 등) 조회를 되풀이하지 않는다.
 */
export function AdminQuery<T>({
  load,
  children,
}: {
  load: () => Promise<T>;
  children: (data: T) => ReactNode;
}) {
  const loadRef = useRef(load);
  useEffect(() => {
    loadRef.current = load;
  });
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<
    { data: T } | { error: ReturnType<typeof toApiError> } | null
  >(null);

  useEffect(() => {
    let current = true;
    loadRef.current().then(
      (data) => {
        if (current) setResult({ data });
      },
      (error: unknown) => {
        if (current) setResult({ error: toApiError(error) });
      },
    );
    return () => {
      current = false;
    };
  }, [attempt]);

  if (!result) return <p role="status">불러오는 중이에요.</p>;
  if ("data" in result) return children(result.data);
  if (result.error.kind === "auth") return <LoginGate />;
  if (result.error.kind === "forbidden") return <AdminDenied />;
  return (
    <div className={`${boxClass} p-4`} role="alert">
      <p>{result.error.message}</p>
      <Button
        variant="ghost"
        onClick={() => {
          setResult(null);
          setAttempt((value) => value + 1);
        }}
      >
        다시 시도
      </Button>
    </div>
  );
}

export function PageControls({
  page,
  hasNext,
  change,
}: {
  page: number;
  hasNext: boolean;
  change: (page: number) => void;
}) {
  if (!page && !hasNext) return null;
  return (
    <nav className="flex items-center gap-3" aria-label="목록 페이지">
      <Button
        size="sm"
        variant="ghost"
        disabled={!page}
        onClick={() => change(page - 1)}
      >
        이전
      </Button>
      <span className="text-13 text-muted">{page + 1}페이지</span>
      <Button
        size="sm"
        variant="ghost"
        disabled={!hasNext}
        onClick={() => change(page + 1)}
      >
        다음
      </Button>
    </nav>
  );
}

export function AdminTable({
  headings,
  children,
}: {
  headings: string[];
  children: ReactNode;
}) {
  return (
    <div className={`${boxClass} overflow-x-auto`}>
      <table className="w-full border-collapse text-left text-14 [&_td]:p-3 [&_th]:p-3 [&_tr+tr]:border-t [&_tr+tr]:border-border">
        <thead className="bg-light">
          <tr>
            {headings.map((heading) => (
              <th key={heading} scope="col">
                {heading}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  );
}
