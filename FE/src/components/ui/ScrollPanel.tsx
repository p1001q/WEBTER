"use client";

import {
  useEffect,
  useRef,
  useState,
  type ElementType,
  type ReactNode,
} from "react";

/**
 * 안쪽에서 스크롤되는 목록. 한 번 클릭하기 전에는 마우스가 올라가 있어도 휠이 페이지를 스크롤하고,
 * 영역을 클릭하면 그 안에서만 스크롤된다. 영역 밖을 누르면 다시 페이지 스크롤로 돌아간다.
 */
export function ScrollPanel({
  as: Tag = "div",
  className,
  children,
  ...rest
}: {
  as?: ElementType;
  className?: string;
  children: ReactNode;
  "data-component"?: string;
}) {
  const ref = useRef<HTMLElement>(null);
  const [active, setActive] = useState(false);
  useEffect(() => {
    const el = ref.current;
    if (!el || active) return;
    // 활성화 전에는 휠을 안쪽이 아니라 페이지가 받게 넘긴다
    const wheel = (e: WheelEvent) => {
      if (e.ctrlKey) return;
      e.preventDefault();
      window.scrollBy({ left: e.deltaX, top: e.deltaY });
    };
    el.addEventListener("wheel", wheel, { passive: false });
    return () => el.removeEventListener("wheel", wheel);
  }, [active]);
  useEffect(() => {
    if (!active) return;
    const outside = (e: PointerEvent) => {
      if (!ref.current?.contains(e.target as Node)) setActive(false);
    };
    document.addEventListener("pointerdown", outside);
    return () => document.removeEventListener("pointerdown", outside);
  }, [active]);
  return (
    <Tag
      ref={ref}
      className={className}
      data-scroll-active={active ? "" : undefined}
      onPointerDown={() => setActive(true)}
      {...rest}
    >
      {children}
    </Tag>
  );
}
