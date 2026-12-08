import type { Metadata } from "next";
import { noindexMetadata } from "@/lib/seo";
import { GenericPageSkeleton } from "@/components/service/PageSkeletons";
import { AuthGate } from "../../_components/AuthGate";
import { ChargeScreen } from "./ChargeScreen";

export const metadata: Metadata = noindexMetadata("웹전 테스트 충전");

type Q = string | string[] | undefined;
const one = (v: Q) => (typeof v === "string" ? v : undefined);

export default async function ChargePage({
  searchParams,
}: {
  searchParams: Promise<Record<string, Q>>;
}) {
  const q = await searchParams;
  return (
    <AuthGate fallback={<GenericPageSkeleton />}>
      <ChargeScreen
        product={one(q.product)}
        paymentKey={one(q.paymentKey)}
        orderId={one(q.orderId)}
        amount={one(q.amount)}
        failed={one(q.failed) !== undefined}
        message={one(q.message)}
      />
    </AuthGate>
  );
}
