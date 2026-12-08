"use client";

import { useEffect, useState } from "react";
import { Button } from "@/components/ui/Button";
import { selectClass } from "@/components/ui/field";
import {
  makePromoPng,
  PROMO_FORMATS,
  type PromoFormat,
} from "@/lib/promoImage";
import { useWtUi } from "@/providers/context";

/**
 * 기본 SNS 홍보 이미지(서비스 전용). 규격(1:1·9:16)마다 고정된 템플릿 하나로 서비스명·소개·썸네일·로고·QR 코드를 자동 구성하고
 * PNG 로 내려받는다. 위치·글꼴·색 편집은 제공하지 않는다. 브라우저에서 만들어 서버에 저장하지 않는다.
 */
export function PromoImagePanel({
  name,
  tagline,
  thumbUrl,
  qrUrl,
}: {
  name: string;
  tagline: string;
  thumbUrl: string | null;
  /** 선택한 QR 코드(기본 QR 코드 또는 자신의 캠페인 QR)의 주소 */
  qrUrl: string;
}) {
  const wt = useWtUi();
  const [format, setFormat] = useState<PromoFormat>("square");
  const [made, setMade] = useState<{
    url: string;
    usedThumb: boolean;
    /** 만들 때의 규격·QR. 지금 선택과 다르면 낡은 이미지라 보여 주지 않는다 */
    key: string;
  } | null>(null);
  const preview = made && made.key === `${format}|${qrUrl}` ? made : null;
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    return () => {
      if (made) URL.revokeObjectURL(made.url);
    };
  }, [made]);

  const make = async () => {
    if (busy) return;
    setBusy(true);
    try {
      const { blob, usedThumb } = await makePromoPng(format, {
        name,
        tagline,
        thumbUrl,
        qrUrl,
      });
      setMade({
        url: URL.createObjectURL(blob),
        usedThumb,
        key: `${format}|${qrUrl}`,
      });
    } catch {
      wt.toast("홍보 이미지를 만들지 못했어요.", { err: true });
    } finally {
      setBusy(false);
    }
  };

  const download = () => {
    if (!preview) return;
    const a = document.createElement("a");
    a.href = preview.url;
    a.download = `webter-promo-${format}.png`;
    document.body.appendChild(a);
    a.click();
    a.remove();
  };

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-border p-4">
      <p className="m-0 text-13 font-bold">SNS 홍보 이미지</p>
      <p className="m-0 text-12 text-muted">
        위에서 고른 QR 코드가 들어가요. 서비스명·소개·썸네일은 등록 정보로 자동
        채워져요.
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <select
          className={`${selectClass} w-auto`}
          aria-label="이미지 규격"
          value={format}
          onChange={(e) => setFormat(e.target.value as PromoFormat)}
        >
          {PROMO_FORMATS.map((f) => (
            <option key={f.value} value={f.value}>
              {f.label}
            </option>
          ))}
        </select>
        <Button size="sm" variant="ghost" onClick={make} disabled={busy}>
          {busy ? "만드는 중…" : "이미지 만들기"}
        </Button>
        <Button size="sm" onClick={download} disabled={!preview}>
          PNG 저장
        </Button>
      </div>
      {preview && (
        <>
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={preview.url}
            alt="홍보 이미지 미리보기"
            className="max-h-[320px] w-auto max-w-full self-center rounded-md border border-border"
          />
          {!preview.usedThumb && (
            <p className="m-0 text-12 text-muted">
              썸네일을 불러오지 못해 기본 배경으로 만들었어요.
            </p>
          )}
        </>
      )}
    </div>
  );
}
