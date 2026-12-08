"use client";

import { useState, type CSSProperties, type ReactNode } from "react";
import { cx } from "@/lib/cx";
import { shimmer } from "./Skeleton";
import { getImageProps } from "next/image";
import { optimizableImage } from "@/lib/imageDelivery";

/** 원본은 유지하고 표시 크기에 맞춘 공개 이미지 파생 파일을 제공한다. */
function deliveredImage(src: string, sizes: string) {
  if (!optimizableImage(src)) return { src };
  const { props } = getImageProps({
    src,
    alt: "",
    width: 1600,
    height: 1000,
    sizes,
  });
  return { src: props.src, srcSet: props.srcSet, sizes: props.sizes };
}

/**
 * 이미지 주소가 깨졌을 때(삭제됨·접근 차단·형식 오류) 브라우저의 깨진 이미지 표시 대신 fallback 을 그린다.
 * 서버에서 먼저 그려진 이미지가 hydration 전에 이미 실패했다면 onError 를 받지 못하므로 로드 상태를 직접 확인한다.
 */
function useBadImage(src: string) {
  const [failed, setFailed] = useState(false);
  const [loaded, setLoaded] = useState(false);
  // 주소가 바뀌면 이전 실패는 버린다(같은 주소로 되돌아와도 다시 불러온다)
  const [seen, setSeen] = useState(src);
  if (seen !== src) {
    setSeen(src);
    setFailed(false);
    setLoaded(false);
  }
  const onError = () => setFailed(true);
  const onLoad = () => setLoaded(true);
  const attach = (el: HTMLImageElement | null) => {
    if (!el?.complete) return;
    if (el.naturalWidth === 0) setFailed(true);
    else setLoaded(true);
  };
  return [failed, onError, attach, loaded, onLoad] as const;
}

interface ImgProps {
  src: string;
  sizes?: string;
  className?: string;
  style?: CSSProperties;
  /** 이미지를 못 불러왔을 때 대신 그릴 것 */
  fallback: ReactNode;
}

/** 이미지 한 장. 실패하면 이미지 자리에 fallback 을 그린다 */
export function SafeImg({
  src,
  sizes = "(max-width: 640px) 100vw, 672px",
  className,
  style,
  fallback,
}: ImgProps) {
  const [failed, onError, attach, loaded, onLoad] = useBadImage(src);
  if (failed) return <>{fallback}</>;
  return (
    // 신뢰한 공개 저장소만 최적화하고 외부·data/blob 주소는 원래 방식으로 표시한다.
    // eslint-disable-next-line @next/next/no-img-element
    <img
      ref={attach}
      {...deliveredImage(src, sizes)}
      alt=""
      className={cx(
        className,
        "transition-opacity duration-300",
        !loaded && "opacity-0",
      )}
      style={style}
      onError={onError}
      onLoad={onLoad}
    />
  );
}

/** 틀(div) 안의 이미지. 실패하면 틀째로 fallback 으로 바꾼다 */
export function ImgFrame({
  src,
  sizes = "(max-width: 640px) 100vw, 672px",
  frameClassName,
  frameStyle,
  imgClassName,
  imgStyle,
  fallback,
}: {
  src: string;
  sizes?: string;
  frameClassName?: string;
  frameStyle?: CSSProperties;
  imgClassName?: string;
  imgStyle?: CSSProperties;
  fallback: ReactNode;
}) {
  const [failed, onError, attach, loaded, onLoad] = useBadImage(src);
  if (failed) return <>{fallback}</>;
  return (
    <div className={cx(frameClassName, !loaded && shimmer)} style={frameStyle}>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        ref={attach}
        {...deliveredImage(src, sizes)}
        alt=""
        className={cx(
          imgClassName,
          "transition-opacity duration-300",
          !loaded && "opacity-0",
        )}
        style={imgStyle}
        onError={onError}
        onLoad={onLoad}
      />
    </div>
  );
}
