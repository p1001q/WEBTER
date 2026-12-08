"use client";

import { useId, useState } from "react";
import type { ChargeProduct } from "@/api/walletTypes";
import { Button } from "@/components/ui/Button";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import { cx } from "@/lib/cx";
import { ChargeCheckout } from "./ChargeCheckout";

const won = (n: number) => n.toLocaleString("ko-KR");

/**
 * 웹전 탭의 충전 모달. 상품을 고른 뒤 같은 모달 안에서 토스페이먼츠 테스트 결제창을 연다.
 * 결제창이 끝나면 충전 페이지로 돌아와 서버가 승인·검증한다. 실제 결제는 일어나지 않는다.
 */
export function ChargeModal({
  products,
  initialProductId,
  onClose,
}: {
  products: ChargeProduct[];
  initialProductId?: number;
  onClose: () => void;
}) {
  const hid = useId();
  const [picked, setPicked] = useState<number | null>(initialProductId ?? null);
  return (
    <Modal onClose={onClose} labelledBy={hid} width={560}>
      <h3 id={hid}>웹전 테스트 충전</h3>
      <Note tone="butter">
        토스페이먼츠 테스트 결제예요. 실제로 돈이 빠져나가지 않고, 충전한 웹전은
        테스트 웹전 지갑에 들어가요. 테스트 웹전은 분석 이용권 확인에만 쓰고
        하입에는 쓸 수 없어요.
      </Note>
      <div className="mt-4">
        {picked === null ? (
          <ul className="m-0 grid list-none gap-2 p-0">
            {products.map((p) => (
              <li key={p.id}>
                <button
                  type="button"
                  className={cx(
                    "flex w-full cursor-pointer items-center justify-between gap-3 rounded-md border border-border bg-card px-4 py-3.5 text-left",
                    "transition-colors hover:border-border-strong hover:bg-light",
                  )}
                  onClick={() => setPicked(p.id)}
                >
                  <span className="text-18 font-extrabold text-ink">
                    {won(p.amountKrw)}원
                  </span>
                  <span className="text-15 font-semibold text-text-2">
                    웹전 {won(p.webjeon)}개
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <ChargeCheckout
            key={picked}
            productId={picked}
            footer={
              <Button variant="ghost" onClick={() => setPicked(null)}>
                다른 상품 고르기
              </Button>
            }
          />
        )}
      </div>
    </Modal>
  );
}
