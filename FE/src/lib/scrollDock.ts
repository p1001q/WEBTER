/*
 * 스크롤 방향에 따라 조작 요소가 나타나고 사라지는 동작(헤드룸을 여러 줄의 요소에 적용).
 *
 * - 줄은 data-dock-row 로 표시한다. 지금은 tabs(홈·급상승… 메인 탭 줄)만 쓰고, period(인기 기간)·tools(필터·보기 방식)는 표시하지 않아 따라오지 않는다.
 *   여러 줄을 쓰면 위에서 아래(tabs → period → tools)가 최종 고정 배치이고 나타나는 순서는 아래 줄부터다.
 * - 요소는 원래 자리에 그대로 두고 transform(translateY)만 바꾼다. 레이아웃은 변하지 않아 본문이 뛰지 않는다.
 * - 요소가 보이는 위치 = max(원래 위치, 고정 위치 - 숨김). 페이지 위쪽에서는 원래 위치가 그대로 보이고,
 *   아래로 스크롤해 원래 위치가 지나간 뒤에는 고정 위치에 붙었다가 스크롤량만큼 헤더 아래로 사라진다.
 * - 위로 스크롤하면 아래 줄(tools)부터 헤더 아래 경계에서 나와 자기 고정 위치까지 내려와 붙고, 이어서 period, 마지막으로 tabs 가 붙는다.
 *   진행량 p 는 스크롤 이동량(px)을 그대로 쌓는다(점진적으로 드러나고, 한꺼번에 튀지 않는다).
 */

const ORDER = ["tabs", "period", "tools"] as const;
/** 고정된 줄 사이 간격(px) */
const GAP = 8;

interface Row {
  list: HTMLElement[];
  /** 줄 높이 */
  h: number;
  /** 원래 위치(헤더 아래 경계 기준) */
  natural: number;
  /** 모두 나온 뒤의 고정 위치(헤더 아래 경계 기준) */
  dockY: number;
}

/** 줄마다 얼마나 내려와야 하는지(고정 위치까지의 거리) = 헤더 뒤에서 나와 자기 칸에 닿는 거리 */
const travel = (r: Row) => r.dockY + r.h;

function measure(): { rows: Row[]; top: number } {
  const header = document.getElementById("app-header");
  const top = header ? header.getBoundingClientRect().bottom : 0;
  const all = Array.from(
    document.querySelectorAll<HTMLElement>("[data-dock-row]"),
  );
  let y = 0;
  const rows: Row[] = [];
  for (const name of ORDER) {
    const list = all.filter((e) => e.dataset.dockRow === name);
    if (!list.length) continue;
    const ref = list[0];
    const shift = Number(ref.dataset.dockShift ?? 0);
    const h = Math.max(...list.map((e) => e.offsetHeight));
    rows.push({
      list,
      h,
      natural: ref.getBoundingClientRect().top - shift - top,
      dockY: y,
    });
    y += h + GAP;
  }
  return { rows, top };
}

function place(row: Row, shift: number, hidden: boolean) {
  for (const el of row.list) {
    el.dataset.dockShift = String(shift);
    el.style.transform = shift ? `translateY(${shift}px)` : "";
    el.style.position = shift ? "relative" : "";
    el.style.zIndex = shift ? "15" : "";
    el.style.visibility = hidden ? "hidden" : "";
    if (shift > 0.5) el.setAttribute("data-docked", "");
    else el.removeAttribute("data-docked");
  }
}

/** 스크롤 이동량으로 요소를 움직이는 동작을 붙인다. 떼면 모든 요소를 원래대로 돌려 놓는다 */
export function attachScrollDock(): () => void {
  let last = window.scrollY;
  // 페이지 위쪽에서 시작하면 모두 나온 상태(원래 자리), 중간에서 시작하면 숨긴 상태
  let p = last > 0 ? 0 : Number.POSITIVE_INFINITY;
  let frame = 0;

  const update = () => {
    frame = 0;
    const { rows } = measure();
    const total = rows.reduce((sum, r) => sum + travel(r), 0);
    p = Math.min(Math.max(p, 0), total);
    // 나오는 순서는 아래 줄부터(tools → period → tabs). 앞선 줄이 자리를 잡은 뒤 다음 줄이 나온다
    let start = 0;
    const reveal = new Map<Row, number>();
    for (const r of [...rows].reverse()) {
      const d = travel(r);
      reveal.set(r, Math.min(Math.max((p - start) / d, 0), 1));
      start += d;
    }
    for (const r of rows) {
      const f = reveal.get(r) ?? 0;
      const dock = r.dockY - (1 - f) * travel(r);
      const shown = Math.max(r.natural, dock);
      // 헤더 뒤로 완전히 들어간 요소는 보이지도 포커스되지도 않게 한다
      place(r, Math.max(0, shown - r.natural), shown + r.h <= 0.5);
    }
  };
  const schedule = () => {
    if (!frame) frame = requestAnimationFrame(update);
  };
  const onScroll = () => {
    const y = window.scrollY;
    p -= y - last;
    last = y;
    schedule();
  };
  window.addEventListener("scroll", onScroll, { passive: true });
  window.addEventListener("resize", schedule);
  // 화면이 막 그려졌을 때 요소가 아직 없을 수 있어 몇 번 더 맞춘다
  const timers = [0, 120, 500].map((ms) => window.setTimeout(schedule, ms));
  schedule();
  return () => {
    window.removeEventListener("scroll", onScroll);
    window.removeEventListener("resize", schedule);
    timers.forEach(window.clearTimeout);
    if (frame) cancelAnimationFrame(frame);
    for (const el of document.querySelectorAll<HTMLElement>(
      "[data-dock-row]",
    )) {
      el.style.transform = "";
      el.style.position = "";
      el.style.zIndex = "";
      el.style.visibility = "";
      el.removeAttribute("data-docked");
      delete el.dataset.dockShift;
    }
  };
}
