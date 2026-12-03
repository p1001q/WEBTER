"use client";

import { useState } from "react";
import { realAuth } from "@/api/auth/config";
import { Footer } from "@/components/layout/Footer";
import { LoginGate } from "@/components/layout/Restricted";
import { Button } from "@/components/ui/Button";
import { useWt } from "@/providers/context";
import { AdminDenied } from "./AdminShared";
import {
  CollectionsSection,
  ServicesSection,
  TeamsSection,
} from "./AssetsSection";
import { CommunitySection } from "./CommunitySection";
import { DashboardSection } from "./DashboardSection";
import { InquiriesSection } from "./InquiriesSection";
import { MembersSection } from "./MembersSection";
import { HistorySection, NoticesSection } from "./NoticesHistorySections";
import { ReportsSection } from "./ReportsSection";
import { SECTIONS, type Go, type Preset, type Section } from "./sections";
import { CampaignsSection, TaxonomySection } from "./TaxonomyCampaignsSections";

const tabs = Object.keys(SECTIONS) as Section[];

export function AdminScreen() {
  const wt = useWt();
  if (!wt.sessionReady)
    return (
      <p className="page-wrap" role="status">
        세션을 확인하는 중이에요.
      </p>
    );
  if (!wt.me) return <LoginGate />;
  if (!realAuth || wt.me.role !== "ADMIN") return <AdminDenied />;
  return <AdminWorkspace key={wt.me.id} />;
}

/**
 * 운영진 화면. 화면에 보이는 메뉴는 편의일 뿐이고, 모든 관리자 API는 서버가 요청마다 현재 운영진 권한을 다시 확인해요.
 * 권한이 회수되면 다음 요청부터 모든 목록·조치가 거절돼요.
 */
function AdminWorkspace() {
  const [view, setView] = useState<{
    section: Section;
    preset: Preset;
    n: number;
  }>({
    section: "dashboard",
    preset: {},
    n: 0,
  });
  const go: Go = (section, preset = {}) =>
    setView((current) => ({ section, preset, n: current.n + 1 }));
  const { section, preset } = view;
  const props = { preset, go };
  return (
    <>
      <div className="page-wrap grid gap-5 py-8">
        <h1 className="m-0 text-28 font-extrabold">관리자 페이지</h1>
        <nav className="flex flex-wrap gap-2" aria-label="관리자 메뉴">
          {tabs.map((tab) => (
            <Button
              key={tab}
              size="sm"
              variant={section === tab ? "primary" : "ghost"}
              aria-pressed={section === tab}
              onClick={() => go(tab)}
            >
              {SECTIONS[tab]}
            </Button>
          ))}
        </nav>
        <h2 className="m-0 text-20 font-bold">{SECTIONS[section]}</h2>
        {/* 메뉴를 바꾸거나 다른 곳에서 이동할 때마다 새로 마운트해 조건·선택 상태를 초기화한다 */}
        <div key={`${section}:${view.n}`}>
          {section === "dashboard" && <DashboardSection go={go} />}
          {section === "members" && <MembersSection {...props} />}
          {section === "services" && <ServicesSection {...props} />}
          {section === "teams" && <TeamsSection {...props} />}
          {section === "collections" && <CollectionsSection {...props} />}
          {section === "reports" && <ReportsSection {...props} />}
          {section === "community" && <CommunitySection {...props} />}
          {section === "inquiries" && <InquiriesSection {...props} />}
          {section === "campaigns" && <CampaignsSection />}
          {section === "taxonomy" && <TaxonomySection />}
          {section === "notices" && <NoticesSection />}
          {section === "history" && <HistorySection />}
        </div>
      </div>
      <Footer />
    </>
  );
}
