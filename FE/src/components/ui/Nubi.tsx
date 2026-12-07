import { NUBI_ASSETS, type NubiVariant } from "@/lib/nubiAssets";

/** 안내 문구가 의미를 전달한다. 누비는 장식이며 동작 줄이기 설정에는 정지 자산만 요청한다. */
export function Nubi({
  variant,
  size = 208,
}: {
  variant: NubiVariant;
  size?: number;
}) {
  const asset = NUBI_ASSETS[variant];
  return (
    <picture
      data-nubi={variant}
      style={{ display: "block", marginInline: "auto", maxWidth: "100%" }}
    >
      <source
        media="(prefers-reduced-motion: reduce)"
        srcSet={asset.still}
        type="image/webp"
      />
      <img
        src={asset.motion}
        alt=""
        aria-hidden="true"
        width={256}
        height={256}
        decoding="async"
        draggable={false}
        style={{
          display: "block",
          width: size,
          maxWidth: "100%",
          height: "auto",
        }}
      />
    </picture>
  );
}
