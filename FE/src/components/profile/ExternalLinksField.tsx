"use client";

import type { LinkKind } from "@/api/types";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import {
  fieldClass,
  inputClass,
  labelClass,
  optionalClass,
  selectClass,
} from "@/components/ui/field";
import { LINK_LABEL } from "@/domain/options";
import { POLICY } from "@/domain/policy";
import { PROFILE_LINK_MAX, linkCheck } from "@/domain/profileLinks";
import { cx } from "@/lib/cx";

export type LinkRow = [LinkKind, string];

/** 아직 고르지 않은 첫 링크 종류(추가 버튼이 새 줄에 넣는다) */
export const nextLinkKind = (links: readonly LinkRow[]) =>
  (Object.keys(LINK_LABEL) as LinkKind[]).find(
    (k) => !links.some(([selected]) => selected === k),
  );

/**
 * 외부 링크 입력(종류 선택·주소·삭제·추가). 개인 프로필과 팀 프로필이 함께 쓴다.
 * 줄 목록은 호출하는 쪽이 갖는다. 주소 검사는 줄마다 여기서 하고, 같은 종류가 겹치는 규칙은 호출하는 쪽이 정해 duplicate 로 알려 준다.
 */
export function ExternalLinksField({
  links,
  onChange,
  duplicate,
}: {
  links: LinkRow[];
  onChange: (next: LinkRow[]) => void;
  duplicate: boolean;
}) {
  const errs = links.map(([k, u]) => linkCheck(k, u));
  const next = nextLinkKind(links);
  return (
    <div className={fieldClass}>
      <span className={labelClass}>
        외부 링크 <span className={optionalClass}>선택</span>
      </span>
      {links.map(([k, url], i) => (
        <div key={i} className="flex flex-col gap-1.5">
          <div
            role="group"
            aria-label={`외부 링크 ${i + 1}`}
            className="grid grid-cols-[140px_1fr_auto] gap-2"
          >
            <select
              className={selectClass}
              aria-label="링크 종류"
              value={k}
              onChange={(e) =>
                onChange(
                  links.map((l, j) =>
                    j === i ? [e.target.value as LinkKind, l[1]] : l,
                  ),
                )
              }
            >
              {Object.entries(LINK_LABEL).map(([v, l]) => (
                <option key={v} value={v}>
                  {l}
                </option>
              ))}
            </select>
            <input
              className={cx(inputClass, errs[i] && "border-wine!")}
              aria-label="링크 주소"
              maxLength={PROFILE_LINK_MAX}
              aria-invalid={!!errs[i]}
              value={url}
              onChange={(e) =>
                onChange(
                  links.map((l, j) => (j === i ? [l[0], e.target.value] : l)),
                )
              }
            />
            <IconButton
              aria-label="링크 삭제"
              onClick={() => onChange(links.filter((_, j) => j !== i))}
            >
              <Icon name="close" size={16} />
            </IconButton>
          </div>
          {errs[i] && <FieldMessage state="err">{errs[i]}</FieldMessage>}
        </div>
      ))}
      {duplicate && (
        <FieldMessage state="err">
          같은 종류의 링크는 하나만 저장할 수 있어요.
        </FieldMessage>
      )}
      {links.length < POLICY.maxProfileLinks && next && (
        <Button
          variant="ghost"
          size="sm"
          className="self-start"
          onClick={() => onChange([...links, [next, ""]])}
        >
          <Icon name="plus" size={14} />
          링크 추가
        </Button>
      )}
    </div>
  );
}
