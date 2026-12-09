"use client";

import { useRouter } from "next/navigation";
import {
  beginAnalyticsAction,
  trackAnalyticsEvent,
} from "@/lib/analyticsEvents";
import { analyticsNavigate } from "@/lib/analyticsRuntime";
import {
  Suspense,
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
  type ReactNode,
  type SetStateAction,
} from "react";
import { createApi } from "@/api";
import {
  fetchSession,
  googleLoginUrl,
  memberToUser,
  submitLogout,
  submitProfile,
  submitSignup,
  submitWithdraw,
} from "@/api/auth/authApi";
import { shareVersion } from "@/domain/shareLink";
import { shareUrl } from "@/domain/shareTarget";
import { ownTrack } from "@/components/analytics/OwnAnalytics";
import { HIDDEN_NICKNAME, reportKey } from "@/domain/report";
import { realAuth } from "@/api/auth/config";
import { DEMO_KEYS, demoMe, demoSet } from "@/lib/demoMode";
import { useDemoBlank } from "@/lib/useDemoBlank";
import { blankedData } from "./demoBlankData";
import { getJson } from "@/api/auth/http";
import { teamApi } from "@/api/teams";
import { blockedTeamsOf } from "@/domain/team";
import type { TeamSummary } from "@/api/teamTypes";
import { ApiError, failureText, toApiError } from "@/api/errors";
import {
  makersOf,
  mapService,
  type BackendService,
} from "@/api/real/serviceApi";
import type {
  Comment,
  Notification,
  Review,
  Service,
  SessionState,
  Snapshot,
  User,
} from "@/api/types";
import type { WebterApi } from "@/api/webterApi";
import type { ToastContent } from "@/components/ui/Toast";
import {
  FILTER_DEFAULT,
  sameCategories,
  type FilterState,
} from "@/domain/filter";
import { gradeOf, reviewAgg } from "@/domain/review";
import { githubCheck } from "@/domain/validation";
import {
  loginBackPath,
  pathFor,
  safeBackPath,
  type RouteName,
  type RouteParams,
} from "@/lib/routes";
import { WtCtx, WtSessionCtx, WtUiCtx } from "./context";
import {
  SESSION_ACTIONS,
  UI_ACTIONS,
  dataOf,
  useStableActions,
  type WtSession,
  type WtUi,
} from "./slices";
import { isMaker } from "@/domain/maker";
import {
  decorateMockComments,
  toggleMockReaction,
  type MockCommentReactions,
} from "@/domain/mockCommentReactions";
import {
  decorateMockReviews,
  toggleMockVote,
  type MockVotes,
} from "@/domain/mockReviewAccess";
import { RouteWatcher } from "./RouteWatcher";
import { useRealInteractions } from "./useRealInteractions";
import { useRealNotifications } from "./useRealNotifications";
import type { ModalState, ToastOptions, ViewMode, WtStore } from "./types";

const MOBILE_MAX = 560;
const LOGIN_PENDING_KEY = "webter.login-pending";
const subscribeResize = (cb: () => void) => {
  window.addEventListener("resize", cb);
  return () => window.removeEventListener("resize", cb);
};

/** 로그아웃 상태의 빈 팀 목록·기본 목록 필터. 렌더마다 새로 만들지 않아 구독한 쪽이 불필요하게 다시 그려지지 않는다 */
const NO_TEAMS: TeamSummary[] = [];
const DEFAULT_LIST_FILTER: FilterState = { ...FILTER_DEFAULT };

/**
 * 서버 layout 이 받아 둔 snapshot 으로 앱 상태를 시작한다. 초기 상태는 렌더링 첫 순간부터 있으므로
 * 화면을 숨기고 기다리지 않는다. API 인스턴스(mock DB)는 provider 마다 따로 만든다.
 */
export function WtProvider({
  snapshot: snap,
  wrapApi,
  children,
}: {
  snapshot: Snapshot;
  /** 개발 도구가 API 호출에 지연·실패를 끼워 넣을 때만 쓴다 */
  wrapApi?: (api: WebterApi) => WebterApi;
  children: ReactNode;
}) {
  const router = useRouter();
  const [api] = useState(() => {
    const base = createApi({ snapshot: snap });
    return wrapApi ? wrapApi(base) : base;
  });

  const [services, setServices] = useState<Service[]>(snap.services);
  const [reviews, setReviews] = useState<Review[]>(snap.reviews);
  // 목업의 리뷰 추천(이 탭에서만 유지된다). 실제 서버에서는 쓰지 않는다
  const [mockVotes, setMockVotes] = useState<MockVotes>({});
  const [mockReactions, setMockReactions] = useState<MockCommentReactions>({});
  const [comments, setComments] = useState<Comment[]>(snap.comments);
  const [notifications, setNotifications] = useState<Notification[]>(
    snap.notifications,
  );
  const [users, setUsers] = useState<Record<string, User>>(snap.users);
  const [meId, setMeId] = useState<string | null>(snap.session.meId);
  const [likes, setLikes] = useState(() => new Set(snap.session.likes));
  const [saves, setSaves] = useState(() => new Set(snap.session.saves));
  const [reported, setReported] = useState(
    () => new Set(snap.session.reported),
  );
  const [guestReviewed, setGuestReviewed] = useState(
    () => new Set(snap.session.guestReviewed),
  );
  /** 의견 없이 추천·비추천만 누른 평가(서비스 id → 평가). 리뷰 목록에는 오르지 않고 집계에만 들어간다 */
  const [votes, setVotes] = useState<Record<string, "up" | "down">>({});
  const viewerEpoch = useRef(0);
  const [todayCount, setTodayCount] = useState(snap.session.todayCount);

  const [side, setSide] = useState(false);
  const [sidebarFolded, setSidebarFolded] = useState(false);
  const [modal, setModal] = useState<ModalState | null>(null);
  const [toastState, setToastState] = useState<ToastContent | null>(null);
  const [viewPref, setView] = useState<ViewMode | null>(null);
  /** 급상승·인기·최신이 함께 쓰는 필터. 탭을 옮겨도, 사이드바에서 골라도 이어진다 */
  const [editedListFilter, setEditedListFilter] = useState<{
    viewerId: string | null;
    filter: FilterState;
  } | null>(null);
  const toastTimer = useRef<ReturnType<typeof setTimeout>>(undefined);
  useEffect(() => {
    const timer = toastTimer;
    return () => clearTimeout(timer.current);
  }, []);

  const isMobile = useSyncExternalStore(
    subscribeResize,
    () => window.innerWidth <= MOBILE_MAX,
    () => false,
  );
  // 보기 방식을 고르기 전에는 모바일은 목록형, 데스크톱은 카드형이다
  const view: ViewMode = viewPref ?? (isMobile ? "list" : "card");

  const closeOverlays = useCallback(() => {
    setModal(null);
    setSide(false);
  }, []);

  // 앱 안에서 이동한 횟수(Navigation API 가 없는 브라우저의 back() 대체 판단용).
  // 뒤로 가기(popstate)는 한 칸 줄이고, replace 는 세지 않는다. 앞으로 가기는 구분할 수 없어
  // 실제보다 적게 셀 수 있지만, 그 오차는 앱 밖으로 나가지 않고 홈으로 가는 쪽이다.
  const navCount = useRef(0);
  const popped = useRef(false);
  const replaced = useRef(false);
  useEffect(() => {
    const h = () => {
      popped.current = true;
      closeOverlays();
    };
    window.addEventListener("popstate", h);
    return () => window.removeEventListener("popstate", h);
  }, [closeOverlays]);
  // 주소가 어떻게 바뀌었든(Link·키보드·코드) 열려 있던 모달·사이드바는 닫는다
  const onRouteChange = useCallback(() => {
    closeOverlays();
    if (popped.current) {
      popped.current = false;
      navCount.current = Math.max(0, navCount.current - 1);
    } else if (replaced.current) replaced.current = false;
    else navCount.current += 1;
  }, [closeOverlays]);

  const me = meId ? (users[meId] ?? null) : null;
  /** 내가 속한 팀(역할 불문). 팀 서비스의 제작자 판단과 팀 화면이 쓴다 */
  const [myTeams, setMyTeams] = useState<TeamSummary[]>([]);
  const myTeamIds = useMemo(
    () => new Set((meId ? myTeams : []).map((t) => t.id)),
    [meId, myTeams],
  );
  const reloadMyTeams = useCallback(async () => {
    try {
      setMyTeams((await teamApi.myTeams()).items);
    } catch {
      // 실패해도 이미 있는 목록으로 계속 쓴다
    }
  }, []);
  useEffect(() => {
    if (!meId) return;
    let live = true;
    teamApi.myTeams().then(
      (r) => live && setMyTeams(r.items),
      () => {
        // 실패해도 이미 있는 목록으로 계속 쓴다
      },
    );
    return () => {
      live = false;
    };
  }, [meId]);
  const defaultListFilter = DEFAULT_LIST_FILTER;
  const listFilter =
    editedListFilter?.viewerId === meId
      ? editedListFilter.filter
      : defaultListFilter;
  const setListFilter = useCallback(
    (next: SetStateAction<FilterState>) => {
      setEditedListFilter((previous) => {
        const active =
          previous?.viewerId === meId ? previous.filter : { ...FILTER_DEFAULT };
        const filter = typeof next === "function" ? next(active) : next;
        return {
          viewerId: meId,
          // 카테고리가 바뀌면 선택한 태그는 해제한다(정책 Q022)
          filter: sameCategories(active.cats, filter.cats)
            ? filter
            : { ...filter, tag: null },
        };
      });
    },
    [meId],
  );

  const toast = useCallback(
    (msg: ToastContent["msg"], opts: ToastOptions = {}) => {
      clearTimeout(toastTimer.current);
      setToastState({ msg, ...opts });
      toastTimer.current = setTimeout(
        () => setToastState(null),
        opts.err ? 5200 : 2800,
      );
    },
    [],
  );

  // 응답을 받지 못한 호출이 있거나 브라우저가 오프라인이면 켜 두고, 다음 호출이 성공하거나 연결이 돌아오면 끈다
  const [offline, setOffline] = useState(false);
  useEffect(() => {
    // 이미 오프라인인 채로 열렸다면 이벤트가 오지 않으므로 지금 상태를 반영한다
    // eslint-disable-next-line react-hooks/set-state-in-effect -- 브라우저 상태는 마운트 뒤에만 읽을 수 있다(서버 렌더링과 어긋나지 않게)
    setOffline(!navigator.onLine);
    const on = () => setOffline(false);
    const off = () => setOffline(true);
    window.addEventListener("online", on);
    window.addEventListener("offline", off);
    return () => {
      window.removeEventListener("online", on);
      window.removeEventListener("offline", off);
    };
  }, []);

  const [analyticsSessionVerified, setAnalyticsSessionVerified] =
    useState(!realAuth);

  /** API 호출을 감싼다. 성공하면 연결 문제 표시를 걷고, 실패하면 공통 처리(연결 배너·로그인 만료 모달)를 한 뒤 다시 던진다 */
  const call = useCallback(async <T,>(run: () => Promise<T>): Promise<T> => {
    const epoch = viewerEpoch.current;
    try {
      const r = await run();
      if (epoch === viewerEpoch.current) setOffline(false);
      return r;
    } catch (e) {
      const err = toApiError(e);
      // 서버가 응답했다면(오류 응답이라도) 연결은 되어 있는 것이다
      if (epoch === viewerEpoch.current) {
        setOffline(err.kind === "network");
        if (err.kind === "auth") {
          setAnalyticsSessionVerified(false);
          setModal({ type: "session" });
        }
      }
      throw err;
    }
  }, []);
  /** 쓰기 동작. 실패하면 이유에 맞는 안내를 띄우고 false 를 돌려준다. 호출한 쪽은 false 면 모달·입력값을 그대로 둔다 */
  const act = async (
    what: string,
    run: () => Promise<void>,
  ): Promise<boolean> => {
    try {
      await call(run);
      return true;
    } catch (e) {
      const err = toApiError(e);
      // 로그인 만료는 모달이 안내한다
      if (err.kind !== "auth") toast(failureText(what, err), { err: true });
      return false;
    }
  };

  const currentPath = useCallback(
    () => window.location.pathname + window.location.search,
    [],
  );
  const goPath = useCallback(
    (path: string, replace = false) => {
      closeOverlays();
      if (analyticsNavigate(path, replace)) return;
      if (replace) {
        // 같은 주소로의 replace 는 주소가 바뀌지 않아 표시가 남지 않도록 건너뛴다
        replaced.current =
          path !== window.location.pathname + window.location.search;
        router.replace(path, { scroll: false });
      } else router.push(path);
    },
    [router, closeOverlays],
  );
  const go = useCallback(
    (
      name: RouteName,
      params: RouteParams = {},
      opts: { replace?: boolean } = {},
    ) => goPath(pathFor(name, params), opts.replace),
    [goPath],
  );
  const back = useCallback(() => {
    // 이전 항목이 같은 사이트의 화면일 때만 뒤로 간다. Navigation API 는 브라우저의 기록 위치를
    // 그대로 보므로 뒤로·앞으로·replace 가 섞여도 정확하다. 없는 브라우저에서는 앱 안 이동 횟수가 있거나
    // 이 문서로 들어오기 직전 화면이 같은 출처일 때만 뒤로 가고, 아니면 홈으로 보낸다.
    const nav = (window as { navigation?: { canGoBack?: boolean } }).navigation;
    const sameOriginReferrer = () => {
      try {
        return (
          !!document.referrer &&
          new URL(document.referrer).origin === window.location.origin
        );
      } catch {
        return false;
      }
    };
    const canGoBack =
      typeof nav?.canGoBack === "boolean"
        ? nav.canGoBack
        : navCount.current > 0 || sameOriginReferrer();
    if (canGoBack) {
      closeOverlays();
      analyticsNavigate("/analytics-history-boundary");
      router.back();
    } else go("home");
  }, [router, closeOverlays, go]);

  const svc = useCallback(
    (id: string | undefined) => services.find((s) => s.id === id),
    [services],
  );
  const isOwner = (s: Service) => isMaker(s, me?.id, myTeamIds);

  const myReviewOf = (sid: string) =>
    me
      ? reviews.find(
          (r) =>
            r.sid === sid &&
            r.a.uid === me.id &&
            (r.a.kind === "member" || r.a.kind === "anon"),
        )
      : undefined;
  const applyService = (s: Service) =>
    setServices((l) => l.map((x) => (x.id === s.id ? s : x)));
  const applyReview = (r: Review) =>
    setReviews((l) => l.map((x) => (x.id === r.id ? r : x)));
  // 늦게 도착한 응답이 로그아웃·탈퇴 뒤의 화면에 이전 회원의 데이터를 넣지 않도록 현재 회원을 따로 들고 있는다
  const meIdRef = useRef<string | null>(null);
  const { actions: realActions, reset: resetInteractions } =
    useRealInteractions({
      viewerEpoch,
      me,
      meId,
      myTeamIds,
      reviews,
      comments,
      setServices,
      setReviews,
      setComments,
      setLikes,
      setSaves,
      setGuestReviewed,
      setUsers,
      setOffline,
      call,
      act,
      toast,
      go,
    });
  // 팀원이 되면 그 서비스가 내 서비스 관리·마이페이지에 보이도록 내 서비스를 다시 받는다
  const reloadMyServices = useCallback(async () => {
    try {
      const { services: mine, makers } = await api.myServices();
      if (
        meIdRef.current === null ||
        !mine.every((m) => m.viewer?.canManage ?? isMaker(m, meIdRef.current))
      )
        return;
      const ids = new Set(mine.map((m) => m.id));
      setServices((l) => [...mine, ...l.filter((x) => !ids.has(x.id))]);
      // 새 팀원처럼 사용자 맵에 없는 제작자도 상세 화면에서 보이게 한다
      setUsers((prev) => ({
        ...Object.fromEntries(makers.map((u) => [u.id, u])),
        ...prev,
      }));
    } catch {
      // 못 받아도 다음 로그인 복원 때 다시 받는다
    }
  }, [api]);
  const realNotifications = useRealNotifications({
    viewerEpoch,
    meId,
    setUsers,
    act,
    toast,
    onJoined: () => {
      void reloadMyTeams();
      void reloadMyServices();
    },
  });
  const resetNotifications = realNotifications.reset;
  const applySession = useCallback(
    (s: SessionState) => {
      meIdRef.current = s.meId;
      if (realAuth) {
        viewerEpoch.current++;
        resetInteractions();
        resetNotifications();
      }
      setMeId(s.meId);
      setLikes(new Set(realAuth ? [] : s.likes));
      setSaves(new Set(realAuth ? [] : s.saves));
      setReported(new Set(s.reported));
      setGuestReviewed(new Set(s.guestReviewed));
      setTodayCount(s.todayCount);
      setVotes({});
    },
    [resetInteractions, resetNotifications],
  );

  // 실제 로그인을 쓸 때는 첫 화면을 그린 뒤 서버 세션을 확인해 로그인 상태를 되살린다.
  // 확인이 끝나기 전에는 로그인이 필요한 화면이 로그인 안내를 띄우지 않도록 sessionReady 로 기다리게 한다.
  const [sessionReady, setSessionReady] = useState(!realAuth);
  const [myServicesReady, setMyServicesReady] = useState(!realAuth);
  useEffect(() => {
    if (!realAuth) return;
    let live = true;
    (async () => {
      try {
        const s = await fetchSession();
        if (!live) return;
        setAnalyticsSessionVerified(
          s.status === "ANONYMOUS" ||
            (s.status === "MEMBER" &&
              (s.member?.role === "USER" || s.member?.role === "ADMIN")),
        );
        const r = await api.adoptMember(
          s.status === "MEMBER" ? memberToUser(s.member) : null,
        );
        if (!live) return;
        // 복원 응답을 지금의 사용자 맵에 합친다. 서버가 알려 준 회원(본인)은 응답이 우선이고,
        // 그 사이 검색 결과로 채택한 공개 제작자는 남긴다(서비스는 남는데 제작자만 사라지지 않게)
        const previousMe = meIdRef.current;
        setUsers((prev) => {
          const kept = { ...prev };
          if (previousMe) delete kept[previousMe];
          return { ...kept, ...r.users };
        });
        applySession(r.session);
        if (s.status === "MEMBER") {
          try {
            if (window.sessionStorage.getItem(LOGIN_PENDING_KEY)) {
              window.sessionStorage.removeItem(LOGIN_PENDING_KEY);
              trackAnalyticsEvent("login", { method: "google" });
            }
          } catch {
            // 저장소를 읽지 못하면 login 이벤트만 생략한다
          }
          // 공개 목록에 없는 내 서비스(비공개 상태 등)도 내 서비스 관리·마이페이지에 보이게 한다
          void (async () => {
            try {
              const { services: mine, makers } = await api.myServices();
              // 요청하는 사이 로그아웃·탈퇴했거나 다른 회원으로 바뀌었으면 반영하지 않는다
              if (
                !live ||
                meIdRef.current === null ||
                !mine.every(
                  (m) => m.viewer?.canManage ?? isMaker(m, meIdRef.current),
                )
              )
                return;
              const ids = new Set(mine.map((m) => m.id));
              setServices((l) => [...mine, ...l.filter((x) => !ids.has(x.id))]);
              setUsers((prev) => ({
                ...Object.fromEntries(makers.map((u) => [u.id, u])),
                ...prev,
              }));
            } catch {
              // 내 서비스를 못 받아도 로그인 복원은 그대로 둔다(공개 서비스는 이미 보인다)
            } finally {
              if (live) setMyServicesReady(true);
            }
          })();
        } else setMyServicesReady(true);
      } catch {
        // 저장된 목업 회원 상태가 서버 확인 실패 뒤에 남지 않도록 비운다
        if (live) {
          setAnalyticsSessionVerified(false);
          setMyServicesReady(true);
          const r = await api.adoptMember(null);
          if (live) applySession(r.session);
        }
      } finally {
        if (live) setSessionReady(true);
      }
    })();
    return () => {
      live = false;
    };
  }, [api, applySession]);
  const flip = (set: Set<string>, id: string, on: boolean) => {
    const n = new Set(set);
    if (on) n.add(id);
    else n.delete(id);
    return n;
  };

  const loginMock = (backPath?: string) =>
    act("로그인하지", async () => {
      const r = await api.login();
      setUsers(r.users);
      applySession(r.session);
      const to = loginBackPath(backPath);
      if (to) goPath(to);
      else go("home");
      toast(to ? "로그인했어요. 보던 페이지로 돌아왔어요." : "로그인했어요.");
    });

  const store: WtStore = {
    me,
    users: me?.profileModerated
      ? {
          ...users,
          [me.id]: { ...me, nick: HIDDEN_NICKNAME, bio: "", avatarImg: null },
        }
      : users,
    services,
    myTeams: meId ? myTeams : NO_TEAMS,
    myTeamIds,
    reloadMyTeams,
    reviews: realAuth
      ? reviews
      : decorateMockReviews(reviews, services, meId, myTeamIds, mockVotes),
    comments: realAuth
      ? comments
      : decorateMockComments(comments, meId, mockReactions),
    notifications: realAuth ? realNotifications.notifications : notifications,
    unreadNotificationCount: realAuth
      ? realNotifications.unreadTotal
      : notifications.filter((n) => !n.read).length,
    notificationPaging: realAuth
      ? {
          hasMore: realNotifications.hasMore,
          hasMoreUnread: realNotifications.hasMoreUnread,
          pending: realNotifications.morePending,
          error: realNotifications.moreError,
          loadMore: (unreadOnly) => void realNotifications.loadMore(unreadOnly),
        }
      : {
          hasMore: false,
          hasMoreUnread: false,
          pending: false,
          loadMore: () => {},
        },
    readNotification: realAuth
      ? realNotifications.read
      : (id) =>
          setNotifications((l) =>
            l.map((n) => (n.id === id ? { ...n, read: true } : n)),
          ),
    readAllNotifications: realAuth
      ? realNotifications.readAll
      : () => setNotifications((l) => l.map((n) => ({ ...n, read: true }))),
    deleteNotification: realAuth
      ? realNotifications.remove
      : (id) => setNotifications((l) => l.filter((n) => n.id !== id)),
    clearNotifications: realAuth
      ? () => void realNotifications.clear()
      : () => setNotifications([]),
    reloadService: async (sid) => {
      if (!realAuth) return;
      try {
        const b = await getJson<BackendService>(`/api/services/${sid}`);
        setServices((l) => l.map((x) => (x.id === sid ? mapService(b) : x)));
        setUsers((prev) => ({
          ...Object.fromEntries(makersOf(b).map((u) => [u.id, u])),
          ...prev,
        }));
      } catch (e) {
        // 팀에서 나가 더는 볼 수 없는 서비스(비공개)는 내 목록에서 뺀다
        if (toApiError(e).kind === "notFound")
          setServices((l) => l.filter((x) => x.id !== sid));
      }
    },
    adoptServices: (found, makers) => {
      setServices((l) => {
        const byId = new Map(l.map((x) => [x.id, x]));
        const added = found.filter((x) => !byId.has(x.id));
        // 이미 있는 서비스는 새 응답의 반응 수가 다를 때만 최신 값으로 바꾼다
        const stale = found.filter((x) => {
          const cur = byId.get(x.id);
          return cur && (cur.likes !== x.likes || cur.saves !== x.saves);
        });
        if (!added.length && !stale.length) return l;
        const fresh = new Map(stale.map((x) => [x.id, x]));
        return [...l.map((x) => fresh.get(x.id) ?? x), ...added];
      });
      setUsers((prev) => ({
        ...Object.fromEntries(makers.map((u) => [u.id, u])),
        ...prev,
      }));
    },
    respondInvite: realAuth
      ? (id, accept) => void realNotifications.respond(id, accept)
      : (id, accept) =>
          setNotifications((l) =>
            l.map((n) =>
              n.id === id && n.invite
                ? {
                    ...n,
                    read: true,
                    invite: {
                      ...n.invite,
                      status: accept ? "ACCEPTED" : "DECLINED",
                    },
                  }
                : n,
            ),
          ),
    likes,
    saves,
    reported,
    guestReviewed,
    todayCount,
    takenHandles: realAuth ? [] : snap.takenHandles,
    sessionReady,
    analyticsSessionVerified,
    notificationsReady: realAuth ? realNotifications.ready : true,
    myServicesReady,
    publicServices: services.filter((s) => s.pub === "public"),
    view,
    setView,
    listFilter,
    setListFilter,
    isMobile,
    side,
    setSide,
    sidebarFolded,
    setSidebarFolded,
    modal,
    setModal,
    toastState,
    toast,
    offline,
    dismissOffline: () => setOffline(false),
    currentPath,
    go,
    back,
    svc,
    agg: (s) => {
      const base = reviewAgg(s, reviews);
      const v =
        me && !isOwner(s) && !myReviewOf(s.id) ? votes[s.id] : undefined;
      if (!v) return base;
      const up = base.up + (v === "up" ? 1 : 0);
      const down = base.down + (v === "down" ? 1 : 0);
      return { ...base, up, down, ...gradeOf(up, down) };
    },
    myVote: (sid) => {
      const r = myReviewOf(sid);
      if (r) return r.rate === "up" || r.rate === "down" ? r.rate : null;
      return votes[sid] ?? null;
    },
    vote: (sid, rate) =>
      store.setVote(sid, store.myVote(sid) === rate ? null : rate),
    // 이미 리뷰가 있으면 평가는 리뷰를 수정해서만 바꾼다(호출하는 쪽이 수정 창을 연다)
    setVote: (sid, next) => {
      if (myReviewOf(sid)) return;
      setVotes((m) => {
        const n = { ...m };
        if (next) n[sid] = next;
        else delete n[sid];
        return n;
      });
    },
    myReview: (sid) => myReviewOf(sid),
    ensureMyReview: async (sid) => myReviewOf(sid) ?? null,
    requireLogin: (fn, reason) => {
      if (me) fn();
      else setModal({ type: "login", reason });
    },

    login: (backPath) => {
      if (realAuth) {
        // 구글 로그인은 백엔드를 거쳐 다녀온다. 끝나면 보던 페이지(신규 사용자는 온보딩)로 돌아온다
        try {
          // 구글에서 돌아온 문서가 로그인 복귀인지 알기 위한 표시(값은 개인정보가 아니다)
          window.sessionStorage.setItem(LOGIN_PENDING_KEY, "1");
        } catch {
          // 표시를 못 남기면 login 이벤트만 생략한다
        }
        window.location.assign(googleLoginUrl(loginBackPath(backPath) ?? "/"));
        return Promise.resolve(true);
      }
      return loginMock(backPath);
    },
    signup: async (data, backPath) => {
      if (me) {
        go("home");
        toast("이미 로그인되어 있어요.");
        return true;
      }
      let policyChanged = false;
      const emit = beginAnalyticsAction();
      const saved = await act("가입하지", async () => {
        const signup = async () => {
          if (!data.consents)
            throw new ApiError("rule", "약관을 불러온 뒤 다시 동의해 주세요.");
          try {
            return await submitSignup({
              handle: data.handle,
              nick: data.nick,
              interests: data.interests ?? [],
              consents: data.consents,
            });
          } catch (e) {
            policyChanged = toApiError(e).code === "USER_409_03";
            throw e;
          }
        };
        const r = realAuth
          ? await api.adoptMember(memberToUser(await signup()))
          : await api.signup({
              handle: data.handle,
              nick: data.nick,
              interests: data.interests ?? [],
            });
        setUsers(r.users);
        applySession(r.session);
        // 가입이 서버에서 끝난 뒤 한 번만 보낸다(본문·아이디·관심사는 보내지 않는다)
        emit("sign_up", { method: "google" });
        const to = safeBackPath(backPath);
        if (to) goPath(to);
        else go("home");
        toast("가입을 마쳤어요. 보던 페이지로 돌아갑니다.");
      });
      return policyChanged ? "policyChanged" : saved;
    },
    logout: () =>
      act("로그아웃하지", async () => {
        if (realAuth) {
          await submitLogout();
          applySession((await api.adoptMember(null)).session);
          if (me?.profileModerated) {
            setUsers((us) => ({
              ...us,
              [me.id]: {
                ...me,
                nick: HIDDEN_NICKNAME,
                bio: "",
                avatarImg: null,
              },
            }));
          }
          // 내 서비스로 합쳐 둔 비공개 서비스는 비회원 화면에 남지 않게 한다
          setServices((l) => l.filter((s) => s.pub === "public"));
        } else applySession(await api.logout());
        go("home");
        toast("로그아웃했어요.");
      }),
    withdraw: () =>
      act("탈퇴 처리하지", async () => {
        // 실제 로그인에서는 서버가 계정을 지운 뒤에 화면의 서비스·리뷰 목업 상태를 정리한다
        if (realAuth) {
          try {
            await submitWithdraw();
          } catch (e) {
            // 마지막 소유자인 팀이 있으면 서버가 거절한다. 탈퇴 창에 그 팀을 알려 정리하도록 안내한다
            const err = toApiError(e);
            if (err.code === "USER_409_04")
              setModal({
                type: "withdraw",
                blockedTeams: blockedTeamsOf(err.data),
              });
            throw e;
          }
        }
        const r = await api.withdraw().catch(async (e) => {
          // 서버 계정은 이미 삭제됐으므로 화면의 로그인 상태도 해제한다
          if (realAuth) {
            applySession((await api.adoptMember(null)).session);
            // 내 서비스로 합쳐 둔 비공개 서비스가 비회원 화면에 남지 않게 한다
            setServices((l) => l.filter((s) => s.pub === "public"));
          }
          throw e;
        });
        setServices(r.services);
        setReviews(r.reviews);
        setComments(r.comments);
        applySession(r.session);
        go("home");
        toast(
          realAuth
            ? "탈퇴 처리했어요."
            : "탈퇴 처리했어요. (데모: 실제 계정은 삭제되지 않아요)",
        );
      }),
    updateMe: async (patch) => {
      let saved: User | undefined;
      await act("프로필을 저장하지", async () => {
        let u: User;
        if (realAuth) {
          // 서버에 저장하고, 서버가 정리한 값(링크 주소 등)을 화면에 반영한다
          u = memberToUser(
            await submitProfile({ ...me!, ...patch }, patch.avatarImg),
          );
          await api.adoptMember(u);
        } else u = await api.updateProfile(patch);
        setUsers((us) => ({ ...us, [u.id]: u }));
        saved = u;
        toast(
          realAuth
            ? "프로필을 저장했어요."
            : "프로필을 저장했어요. (데모: 이 탭에서만 유지돼요)",
        );
      });
      return saved ?? false;
    },

    launch: async (s) => {
      if (s.use !== "live") return;
      const mine = isOwner(s);
      toast(
        <span>
          데모 — 실제로는{" "}
          <b className="font-mono font-medium">
            {s.url.replace("https://", "")}
          </b>{" "}
          이(가) 새 탭에서 열려요.
          {mine ? " 본인 클릭은 집계하지 않아요." : " 이용하기 클릭 +1"}
        </span>,
      );
      // 집계는 사용자에게 보이지 않는 요청이라 실패해도 알리지 않는다
      if (!mine) {
        try {
          applyService(await call(() => api.recordClick(s.id)));
        } catch {
          // 실패했을 때 이전 서비스 값을 다시 넣으면 그 사이 바뀐 값을 덮어쓰므로 아무것도 하지 않는다
        }
      }
    },
    openSource: (s) => {
      if (realAuth) {
        const url = s.github?.trim();
        if (url && !githubCheck(url)) {
          window.open(url, "_blank", "noopener,noreferrer");
          if (s.pub === "public")
            trackAnalyticsEvent("github_link_clicked", {
              target_type: "service",
              link_type: "github",
            });
        }
        return;
      }
      toast(
        <span>
          데모 — 실제로는 GitHub 저장소가 새 탭에서 열려요. 소스 보기는 이용하기
          집계에 넣지 않아요.
        </span>,
      );
    },
    copyLink: async (s) => {
      const emit = beginAnalyticsAction();
      // 미리보기 값이 바뀐 서비스는 주소도 달라지게 해 메신저의 이전 미리보기 캐시를 피한다
      const url = shareUrl(
        window.location.origin,
        pathFor("detail", { id: s.id, v: shareVersion(s) }),
        "link",
      );
      let ok = false;
      try {
        if (navigator.clipboard && window.isSecureContext) {
          await navigator.clipboard.writeText(url);
          ok = true;
        }
      } catch {
        ok = false;
      }
      if (!ok) {
        try {
          const ta = document.createElement("textarea");
          ta.value = url;
          ta.setAttribute("readonly", "");
          ta.style.position = "absolute";
          ta.style.left = "-9999px";
          document.body.appendChild(ta);
          ta.select();
          ok = document.execCommand("copy");
          document.body.removeChild(ta);
        } catch {
          ok = false;
        }
      }
      if (ok) {
        if (s.pub === "public")
          ownTrack({
            type: "share_link_copied",
            targetType: "SERVICE",
            targetId: s.id,
            shareMethod: "link",
          });
        if (s.pub === "public")
          emit("share_link_copied", {
            target_type: "service",
            share_method: "link",
          });
        toast("링크를 복사했어요.");
      } else
        toast(
          <span>
            링크를 복사하지 못했어요. 주소를 직접 복사해 주세요:{" "}
            <span className="font-mono select-all">{url}</span>
          </span>,
          { err: true },
        );
    },
    toggleLike: (id) =>
      act("좋아요를 바꾸지", async () => {
        const r = await api.toggleLike(id);
        applyService(r.service);
        setLikes((l) => flip(l, id, r.on));
        toast(r.on ? "좋아요를 눌렀어요." : "좋아요를 취소했어요.");
      }),
    toggleSave: (id) =>
      act("저장을 바꾸지", async () => {
        const r = await api.toggleSave(id);
        applyService(r.service);
        setSaves((l) => flip(l, id, r.on));
        toast(
          r.on
            ? "저장했어요. 마이페이지에서 다시 볼 수 있어요."
            : "저장을 취소했어요.",
          r.on
            ? { action: "보기", onAction: () => go("mypage", { tab: "saved" }) }
            : {},
        );
      }),
    report: async (input) => {
      const epoch = viewerEpoch.current;
      const key = reportKey(input);
      const markReported = () => {
        if (viewerEpoch.current === epoch) {
          setReported((r) => new Set([...r, key]));
        }
      };
      try {
        const receipt = await call(() => api.report(input));
        if (viewerEpoch.current !== epoch) return false;
        markReported();
        return receipt;
      } catch (e) {
        const err = toApiError(e);
        if (err.code === "REPORT_409_01") markReported();
        if (err.kind !== "auth")
          toast(failureText("신고를 접수하지", err), { err: true });
        return false;
      }
    },
    countView: (s) => {
      // 조회수 집계도 사용자에게 보이지 않는 요청이다
      if (!isOwner(s))
        call(() => api.recordView(s.id)).then(applyService, () => {});
    },

    addReview: (s, role, v) =>
      act("리뷰를 남기지", async () => {
        if (isOwner(s) || role === "maker")
          throw new ApiError(
            "rule",
            "본인 서비스에는 제작자 답변만 남길 수 있어요.",
          );
        const r = await api.addReview(s.id, role, v);
        setReviews((l) => [r, ...l]);
        setVotes((m) => {
          const n = { ...m };
          delete n[s.id];
          return n;
        });
        if (role === "guest") setGuestReviewed((g) => new Set([...g, s.id]));
        toast("리뷰를 남겼어요.");
      }),
    updateReview: (id, v) =>
      act("리뷰를 수정하지", async () => {
        const review = reviews.find((r) => r.id === id);
        const service = services.find((s) => s.id === review?.sid);
        if (service && isOwner(service))
          throw new ApiError(
            "rule",
            "본인 서비스에는 제작자 답변만 남길 수 있어요.",
          );
        applyReview(await api.updateReview(id, v));
        toast("리뷰를 수정했어요.");
      }),
    deleteReview: (id) =>
      act("리뷰를 삭제하지", async () => {
        await api.deleteReview(id);
        setReviews((l) => l.filter((r) => r.id !== id));
        toast("리뷰를 삭제했어요.");
      }),
    setReply: (rid, text) =>
      act(
        text ? "제작자 답변을 등록하지" : "제작자 답변을 삭제하지",
        async () => {
          applyReview(await api.setReply(rid, text));
          toast(
            text ? "제작자 답변을 등록했어요." : "제작자 답변을 삭제했어요.",
          );
        },
      ),

    addComment: (s, v, parentId) =>
      act(parentId ? "답글을 남기지" : "댓글을 남기지", async () => {
        const c = await api.addComment(s.id, v, parentId);
        setComments((l) => [...l, c]);
        toast(parentId ? "답글을 남겼어요." : "댓글을 남겼어요.");
      }),
    updateComment: (id, v) =>
      act("댓글을 수정하지", async () => {
        const c = await api.updateComment(id, v);
        setComments((l) => l.map((x) => (x.id === c.id ? c : x)));
        toast("댓글을 수정했어요.");
      }),
    deleteComment: (id) =>
      act("댓글을 삭제하지", async () => {
        setComments(await api.deleteComment(id));
        toast("댓글을 삭제했어요.");
      }),

    createService: async (data) => {
      let created: Service | null = null;
      await act("서비스를 등록하지", async () => {
        const s = await api.createService(data);
        setServices((l) => [s, ...l]);
        setTodayCount((c) => c + 1);
        created = s;
      });
      return created;
    },
    updateService: (id, patch) =>
      act("서비스를 수정하지", async () => {
        applyService(await api.updateService(id, patch));
      }),
    deleteService: (id) =>
      act("서비스를 삭제하지", async () => {
        await api.deleteService(id);
        setServices((l) => l.filter((s) => s.id !== id));
        setReviews((l) => l.filter((r) => r.sid !== id));
        setComments((l) => l.filter((c) => c.sid !== id));
        setLikes((l) => new Set([...l].filter((x) => x !== id)));
        setSaves((l) => new Set([...l].filter((x) => x !== id)));
        toast("서비스와 리뷰·댓글을 삭제했어요.");
      }),
    checkServiceUrl: (url, selfId) =>
      call(() => api.checkServiceUrl(url, selfId)),

    myReviewStatus: realActions.myReviewStatus,
    loadMyReview: realActions.loadMyReview,
    reviewRevision: realActions.reviewRevision,
    commentRevision: realActions.commentRevision,
    loadReviews: realActions.loadReviews,
    loadComments: realActions.loadComments,
    loadMypage: realActions.loadMypage,
    loadProfile: realActions.loadProfile,
    locateReview: realAuth ? realActions.locateReview : async () => true,
    locateComment: realAuth
      ? realActions.locateComment
      : async (_sid, id) => id,
    reactToComment: realAuth
      ? realActions.reactToComment
      : async (comment) => {
          // 목업은 서버를 부르지 않고 이 탭의 추천 저장소만 바꾼다
          if (!meId || comment.reaction?.canReact === false) return false;
          setMockReactions((r) => toggleMockReaction(r, comment.id, meId));
          return true;
        },
    voteOnReview: realAuth
      ? realActions.voteOnReview
      : async (review, vote) => {
          // 목업은 서버를 부르지 않고 이 탭의 추천 저장소만 바꾼다
          if (!meId || review.permissions?.canVote === false) return false;
          setMockVotes((v) => toggleMockVote(v, review.id, meId, vote));
          return true;
        },
    ...(realAuth ? realActions : {}),
  };

  // 화면 상태(ui)·로그인(session)·서버 데이터(data)를 따로 구독하게 나눠 내려 준다
  const uiActions = useStableActions(store, UI_ACTIONS);
  const sessionActions = useStableActions(store, SESSION_ACTIONS);
  const ui = useMemo<WtUi>(
    () => ({
      view: store.view,
      setView: store.setView,
      listFilter: store.listFilter,
      setListFilter: store.setListFilter,
      isMobile: store.isMobile,
      side: store.side,
      setSide: store.setSide,
      sidebarFolded: store.sidebarFolded,
      setSidebarFolded: store.setSidebarFolded,
      modal: store.modal,
      setModal: store.setModal,
      toastState: store.toastState,
      toast: store.toast,
      offline: store.offline,
      currentPath: store.currentPath,
      go: store.go,
      back: store.back,
      ...uiActions,
    }),
    // 묶음의 값이 그대로면 같은 묶음을 내려 준다(구독한 쪽이 다시 그려지지 않는다)
    [
      store.view,
      store.setView,
      store.listFilter,
      store.setListFilter,
      store.isMobile,
      store.side,
      store.setSide,
      store.sidebarFolded,
      store.setSidebarFolded,
      store.modal,
      store.setModal,
      store.toastState,
      store.toast,
      store.offline,
      store.currentPath,
      store.go,
      store.back,
      uiActions,
    ],
  );
  const session = useMemo<WtSession>(
    () => ({
      me: demoMe(store.me),
      sessionReady: store.sessionReady,
      analyticsSessionVerified: store.analyticsSessionVerified,
      myTeams: store.myTeams,
      myTeamIds: store.myTeamIds,
      reloadMyTeams: store.reloadMyTeams,
      ...sessionActions,
    }),
    [
      store.me,
      store.sessionReady,
      store.analyticsSessionVerified,
      store.myTeams,
      store.myTeamIds,
      store.reloadMyTeams,
      sessionActions,
    ],
  );
  const realData = dataOf(store);
  // 시연 "싹 비움": 서비스 소개는 남기고 반응(조회·좋아요·저장·리뷰·댓글·버전)만 이 화면에서 비운다
  const demoBlank = useDemoBlank();
  const data = useMemo(
    () => (demoBlank ? blankedData(realData) : realData),
    // realData 는 렌더마다 새로 만들어지므로 원본 값이 바뀔 때만 다시 만든다
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [
      demoBlank,
      store.services,
      store.reviews,
      store.comments,
      store.likes,
      store.saves,
      store.notifications,
    ],
  );
  // 시연 리모콘이 보이는 계정인지 기록한다(보기 전환으로 내 정보를 가려도 리모콘은 남아 있어야 한다)
  const realRole = store.me?.role;
  const hasMe = !!store.me;
  useEffect(() => {
    if (!realAuth || !hasMe) return;
    demoSet(DEMO_KEYS.admin, realRole === "ADMIN" ? "1" : null);
  }, [realRole, hasMe]);

  return (
    <WtUiCtx.Provider value={ui}>
      <WtSessionCtx.Provider value={session}>
        <WtCtx.Provider value={data}>
          <Suspense fallback={null}>
            <RouteWatcher onChange={onRouteChange} />
          </Suspense>
          {children}
        </WtCtx.Provider>
      </WtSessionCtx.Provider>
    </WtUiCtx.Provider>
  );
}
