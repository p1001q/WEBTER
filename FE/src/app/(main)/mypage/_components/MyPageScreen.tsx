"use client";

import { useEffect, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { Footer } from "@/components/layout/Footer";
import { CommentListSkeleton } from "@/components/comment/CommentListSkeleton";
import { ReviewListSkeleton } from "@/components/review/ReviewListSkeleton";
import { ServiceListSkeleton } from "@/components/service/ServiceListSkeleton";
import { Avatar } from "@/components/ui/Avatar";
import { ProfileHeaderLayout } from "@/components/profile/ProfileHeaderLayout";
import { CopyHandle } from "@/components/ui/CopyHandle";
import { EmptyState } from "@/components/ui/EmptyState";
import { RouteLink } from "@/components/ui/RouteLink";
import { Tabs } from "@/components/ui/Tabs";
import { cx } from "@/lib/cx";
import { useStartRegistration } from "@/lib/useStartRegistration";
import { useWt } from "@/providers/context";
import { MYPAGE_TABS, type MyPageTab as Tab } from "../tabs";
import type { CollectionsSub } from "../collectionsSub";
import { isMaker } from "@/domain/maker";
import { MyActivityList } from "./MyActivityList";
import { MyServiceList } from "./MyServiceList";
import { SettingsPanel } from "./SettingsPanel";
import { ReflectionsPanel } from "./ReflectionsPanel";
import { MyCollectionsPanel } from "./MyCollectionsPanel";
import { SavedCollectionsPanel } from "./SavedCollectionsPanel";
import { ReportPanel } from "./ReportPanel";
import { WalletPanel } from "./WalletPanel";
import { MyOpinionsPanel, MyPostsPanel } from "./MyCommunityPanels";

const REVIEW_GROUP: Tab[] = ["reviews", "comments", "posts", "opinions"];

/** 마이페이지: 내 서비스·저장한 서비스·내가 쓴 리뷰·프로필 수정 */
export function MyPageScreen({
  tab: tabParam,
  reflectionService,
  collectionsSub: subParam = "mine",
}: {
  tab: Tab;
  /** 저장한 컬렉션 탭의 하위 탭 */
  collectionsSub?: CollectionsSub;
  /** 서비스 상세에서 일지 작성으로 넘어올 때 미리 선택할 서비스 id */
  reflectionService?: string;
}) {
  const wt = useWt();
  const startRegistration = useStartRegistration();
  // 탭이 오른쪽으로 가면 본문도 오른쪽에서, 왼쪽으로 가면 왼쪽에서 들어온다
  const [slide, setSlide] = useState<"r" | "l">("r");
  // 탭은 바로 바뀌고(주소 갱신을 기다리지 않는다), 주소가 바뀌면 그 값을 따른다
  const [tab, setTab] = useState<Tab>(tabParam);
  const [hasReflections, setHasReflections] = useState(
    tabParam === "reflections",
  );
  const goTab = (t: Tab) => {
    setSlide(MYPAGE_TABS.indexOf(t) >= MYPAGE_TABS.indexOf(tab) ? "r" : "l");
    setTab(t);
    if (t === "reflections") setHasReflections(true);
    wt.go("mypage", { tab: t }, { replace: true });
  };
  const [colSub, setColSub] = useState<CollectionsSub>(subParam);
  const goColSub = (sub: CollectionsSub) => {
    setColSub(sub);
    wt.go("mypage", { tab: "collections", sub }, { replace: true });
  };
  const [prevParam, setPrevParam] = useState(`${tabParam}:${subParam}`);
  if (prevParam !== `${tabParam}:${subParam}`) {
    setPrevParam(`${tabParam}:${subParam}`);
    setTab(tabParam);
    setColSub(subParam);
    if (tabParam === "reflections") setHasReflections(true);
  }
  const me = wt.me!;
  const { loadMypage } = wt;
  // 실제 서버 연결에서는 서비스를 가리지 않고 내가 쓴 리뷰·댓글과 저장한 순서를 서버에서 가져온다(실패해도 이미 있는 내용으로 보여 준다)
  // 서버에서 내 리뷰·댓글·저장 순서를 받기 전에는 빈 안내 대신 자리 표시를 보인다
  const [loaded, setLoaded] = useState(!realAuth);
  useEffect(() => {
    loadMypage()
      .catch(() => {})
      .finally(() => setLoaded(true));
  }, [loadMypage]);
  const mine = wt.services.filter((s) => isMaker(s, me.id, wt.myTeamIds));
  // 담은 순서(먼저 담은 것이 앞)를 그대로 둔다. 저장한 서비스의 정렬이 이 순서를 쓴다
  const saved = [...wt.saves].flatMap((id) => wt.svc(id) ?? []);
  const myReviews = wt.reviews.filter(
    (r) => r.permissions?.mine ?? (r.a.uid === me.id && r.a.kind !== "guest"),
  );
  const myComments = wt.comments.filter(
    (c) =>
      !c.deleted &&
      (c.permissions?.mine ?? (c.a.uid === me.id && c.a.kind !== "left")),
  );
  return (
    <>
      <div className="page-wrap">
        <ProfileHeaderLayout
          avatar={<Avatar user={me} size={96} />}
          title={
            <>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
                <h1 className="m-0 flex flex-wrap items-baseline gap-2.5 text-28 font-extrabold tracking-[-0.02em]">
                  {me.nick}
                  <CopyHandle handle={me.handle} />
                  <RouteLink
                    to="profile"
                    params={{ id: me.id }}
                    className="text-13 font-medium text-muted underline underline-offset-[3px] hover:text-ink"
                  >
                    내 프로필 보기
                  </RouteLink>
                </h1>
              </div>
              {me.bio && <p className="m-0 text-text-2">{me.bio}</p>}
            </>
          }
        />
        <Tabs<Tab>
          // 리뷰와 댓글은 한 탭("리뷰·댓글")으로 묶고, 안에서 하위 탭으로 나눈다
          value={REVIEW_GROUP.includes(tab) ? "reviews" : tab}
          onChange={goTab}
          dividerStarts={["saved", "analytics"]}
          items={[
            ["services", "내 서비스", mine.length],
            ["reflections", "개발 일지"],
            ["reviews", "리뷰·댓글", myReviews.length + myComments.length],
            ["saved", "저장한 서비스", saved.length],
            ["collections", "저장한 컬렉션"],
            ["analytics", "리포트"],
            ...(realAuth ? ([["wallet", "웹전"]] as const) : []),
            ["settings", "프로필 설정"],
          ]}
        />
        {REVIEW_GROUP.includes(tab) && (
          <div className="mt-2">
            <Tabs<Tab>
              sub
              value={tab}
              onChange={goTab}
              items={[
                ["reviews", "내가 쓴 리뷰", myReviews.length],
                ["comments", "내가 쓴 댓글", myComments.length],
                ...(realAuth
                  ? ([
                      ["posts", "내가 쓴 글"],
                      ["opinions", "내가 쓴 의견"],
                    ] as const)
                  : []),
              ]}
            />
          </div>
        )}
        {tab === "collections" && (
          <div className="mt-2">
            <Tabs<CollectionsSub>
              sub
              value={colSub}
              onChange={goColSub}
              items={[
                ["mine", "내 컬렉션"],
                ["others", "남의 컬렉션"],
              ]}
            />
          </div>
        )}
        <div
          key={tab}
          hidden={tab === "reflections"}
          className={cx(
            tab === "services" || tab === "saved" || tab === "collections"
              ? "pt-2"
              : "pt-6",
            slide === "r" ? "animate-slide-in-r" : "animate-slide-in-l",
          )}
        >
          {tab === "services" &&
            (!wt.myServicesReady ? (
              <ServiceListSkeleton view="card" />
            ) : mine.length ? (
              <MyServiceList kind="mine" items={mine} />
            ) : (
              <EmptyState
                title="아직 등록한 서비스가 없어요"
                desc="직접 만든 웹 서비스를 등록하고 반응을 받아 보세요."
                action="서비스 등록하기"
                onAction={startRegistration}
                icon="plus"
              />
            ))}
          {tab === "saved" &&
            (!loaded ? (
              <ServiceListSkeleton view="card" />
            ) : saved.length ? (
              <MyServiceList kind="saved" items={saved} />
            ) : (
              <EmptyState
                nubi="restricted"
                title="저장한 서비스가 없어요"
                desc="마음에 드는 서비스를 저장해 두고 나중에 이용해 보세요."
                action="둘러보기"
                onAction={() => wt.go("home")}
                icon="bookmark"
              />
            ))}
          {tab === "collections" &&
            (colSub === "mine" ? (
              <MyCollectionsPanel />
            ) : (
              <SavedCollectionsPanel />
            ))}
          {tab === "analytics" && <ReportPanel />}
          {tab === "wallet" && realAuth && <WalletPanel />}
          {tab === "reviews" &&
            (!loaded ? (
              <ReviewListSkeleton />
            ) : myReviews.length ? (
              <MyActivityList
                kind="reviews"
                reviews={myReviews}
                service={wt.svc}
              />
            ) : (
              <EmptyState
                nubi="error"
                title="아직 쓴 리뷰가 없어요"
                desc="이용해 본 서비스에 리뷰를 남겨 제작자에게 힘이 되어 주세요."
                icon="edit"
              />
            ))}
          {tab === "comments" &&
            (!loaded ? (
              <CommentListSkeleton />
            ) : myComments.length ? (
              <MyActivityList
                kind="comments"
                comments={myComments}
                service={wt.svc}
              />
            ) : (
              <EmptyState
                nubi="error"
                title="아직 쓴 댓글이 없어요"
                desc="서비스 상세의 댓글 탭에서 제작자와 다른 사용자에게 이야기를 남겨 보세요."
                icon="reply"
              />
            ))}
          {tab === "posts" && realAuth && <MyPostsPanel />}
          {tab === "opinions" && realAuth && <MyOpinionsPanel />}
          {tab === "settings" && <SettingsPanel />}
        </div>
        <div hidden={tab !== "reflections"} className="mt-2">
          {hasReflections && (
            <ReflectionsPanel
              key={me.id}
              active={tab === "reflections"}
              initialServiceId={reflectionService}
            />
          )}
        </div>
      </div>
      <Footer />
    </>
  );
}
