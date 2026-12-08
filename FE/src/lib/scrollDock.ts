/*
 * 위로 스크롤하면 다시 나타나는 메인 탭 줄(헤드룸).
 *
 * - 위치 고정은 CSS `position: sticky`가 맡는다(헤더 바로 아래 경계에 브라우저가 직접 붙인다). 그래서 아무리 빠르게
 *   스크롤해도 헤더와 탭 줄 사이에 간격이 벌어지지 않는다.
 * - 이 코드는 숨은 양(hide)만 정한다. 아래로 스크롤하면 스크롤한 만큼(1:1) 위로 접혀 헤더 뒤로 들어가고,
 *   위로 스크롤하면 스크롤한 만큼 헤더 아래에서 나온다. hide 는 항상 위쪽(헤더 뒤)으로만 밀기 때문에
 *   한 박자 늦더라도 간격 대신 덜 나온 모습이 된다. 스크롤 이벤트 안에서 바로 적용한다.
 * - 맨 위(scrollY ≤ 0)에서는 원래 자리와 모양 그대로다.
 */

const SELECTOR = "[data-dock]";

export function attachScrollDock(): () => void {
  let last = window.scrollY;
  // 중간에서 시작하면(새로고침·뒤로 가기) 숨긴 상태로 시작한다
  let hide = last > 0 ? Number.POSITIVE_INFINITY : 0;

  const apply = () => {
    const el = document.querySelector<HTMLElement>(SELECTOR);
    if (!el) return;
    const h = el.offsetHeight;
    hide = window.scrollY <= 0 ? 0 : Math.min(Math.max(hide, 0), h);
    el.style.transform = hide ? `translateY(${-hide}px)` : "";
    // 헤더 뒤로 완전히 들어가면 보이지도 포커스되지도 않게 한다
    el.style.visibility = hide >= h ? "hidden" : "";
    // 맨 위가 아니고 일부라도 보이면 헤더처럼 반투명 배경이 깔린다
    if (window.scrollY > 1 && hide < h) el.setAttribute("data-docked", "");
    else el.removeAttribute("data-docked");
  };
  const onScroll = () => {
    const y = window.scrollY;
    hide += y - last;
    last = y;
    apply();
  };
  window.addEventListener("scroll", onScroll, { passive: true });
  window.addEventListener("resize", apply);
  // 화면이 막 그려졌을 때 줄이 아직 없을 수 있어 몇 번 더 맞춘다
  const timers = [0, 120, 500].map((ms) => window.setTimeout(apply, ms));
  apply();
  return () => {
    window.removeEventListener("scroll", onScroll);
    window.removeEventListener("resize", apply);
    timers.forEach(window.clearTimeout);
    const el = document.querySelector<HTMLElement>(SELECTOR);
    if (el) {
      el.style.transform = "";
      el.style.visibility = "";
      el.removeAttribute("data-docked");
    }
  };
}
