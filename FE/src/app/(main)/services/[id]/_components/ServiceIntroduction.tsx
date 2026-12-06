"use client";

import { useEffect, useId, useRef, useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { MarkdownContent } from "@/components/ui/MarkdownContent";
import { RouteLink } from "@/components/ui/RouteLink";
import { tagClass } from "@/components/ui/Tag";
import { cx } from "@/lib/cx";

/** 소개 전체를 보여 주는 최대 줄 수. 이를 넘으면(11줄 이상) 처음 5줄만 보이고 펼치기·접기를 쓴다 */
const FULL_LINES = 10;
const PREVIEW_LINES = 5;

/**
 * 소개는 마크다운으로 꾸며 보여 준다. 실제 화면에서 10줄 높이까지는 전부 보여 주고,
 * 11줄 이상일 때만 처음 5줄을 보이고 펼치면 나머지가 부드럽게 나타난다.
 */
export function ServiceIntroduction({
  description,
  tags,
}: {
  description: string;
  tags: string[];
}) {
  const contentId = useId();
  const content = useRef<HTMLDivElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [overflow, setOverflow] = useState(false);
  const [fullHeight, setFullHeight] = useState(0);
  const [previewHeight, setPreviewHeight] = useState(0);
  useEffect(() => {
    const element = content.current;
    if (!element) return;
    let alive = true;
    const measure = () => {
      if (!alive) return;
      const lineHeight = Number.parseFloat(
        getComputedStyle(element).lineHeight,
      );
      // 문단·목록이 섞여도 같은 기준으로 접도록 줄 수가 아니라 높이로 잰다
      setOverflow(element.scrollHeight > lineHeight * FULL_LINES + 1);
      setFullHeight(element.scrollHeight);
      setPreviewHeight(lineHeight * PREVIEW_LINES);
    };
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    // 첫 배치와 웹폰트 적용 후에도 줄 수를 다시 확인한다.
    const frame = requestAnimationFrame(measure);
    document.fonts.ready.then(measure);
    return () => {
      alive = false;
      observer.disconnect();
      cancelAnimationFrame(frame);
    };
  }, [description]);
  return (
    <section className="mb-8" aria-label="서비스 소개">
      <h2 className="mb-4 text-18 font-bold">소개</h2>
      <div
        ref={content}
        id={contentId}
        className={cx(
          "text-[15.5px] leading-[1.75]",
          overflow &&
            "overflow-hidden transition-[height] duration-300 ease-[cubic-bezier(0.2,0.8,0.2,1)] motion-reduce:transition-none",
        )}
        style={
          overflow && previewHeight
            ? { height: expanded ? fullHeight : previewHeight }
            : undefined
        }
      >
        {description ? (
          <MarkdownContent
            images={false}
            className="text-[15.5px] leading-[1.75] text-[#3a3a3a] [&>*:first-child]:mt-0 [&>*:last-child]:mb-0"
          >
            {description}
          </MarkdownContent>
        ) : (
          <p className="m-0 text-muted">상세 설명이 아직 없어요.</p>
        )}
      </div>
      {overflow && (
        <button
          type="button"
          aria-controls={contentId}
          aria-expanded={expanded}
          className="mt-3 inline-flex items-center gap-1 text-14 font-semibold text-muted hover:text-ink"
          onClick={() => setExpanded((value) => !value)}
        >
          {expanded ? "접기" : "더보기"}
          <Icon name={expanded ? "chevUp" : "chevDown"} size={16} />
        </button>
      )}
      {tags.length > 0 && (
        <div className="mt-4 flex flex-wrap gap-1.5" aria-label="태그">
          {tags.map((tag) => (
            <RouteLink
              key={tag}
              to="search"
              params={{ q: tag }}
              className={tagClass}
            >
              #{tag}
            </RouteLink>
          ))}
        </div>
      )}
    </section>
  );
}
