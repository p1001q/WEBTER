export const fmt = (n: number) =>
  n >= 10000
    ? (n / 10000).toFixed(1).replace(".0", "") + "만"
    : n >= 1000
      ? (n / 1000).toFixed(1).replace(".0", "") + "k"
      : String(n);
export const fmtNum = (n: number) => n.toLocaleString("ko-KR");
export const fmtDate = (d: string) => {
  d = d.slice(0, 10);
  const [y, m, dd] = d.split("-");
  return `${y}.${m}.${dd}`;
};

/** "n분 전·n시간 전·n일 전·n주일 전·n달 전·n년 전" 형식. 1분 안이면 "방금 전" */
export function fmtRelative(iso: string, now: number = Date.now()): string {
  const t = new Date(iso).getTime();
  if (Number.isNaN(t)) return "";
  const sec = Math.max(0, Math.floor((now - t) / 1000));
  if (sec < 60) return "방금 전";
  const min = Math.floor(sec / 60);
  if (min < 60) return `${min}분 전`;
  const hour = Math.floor(min / 60);
  if (hour < 24) return `${hour}시간 전`;
  const day = Math.floor(hour / 24);
  if (day < 7) return `${day}일 전`;
  if (day < 30) return `${Math.floor(day / 7)}주일 전`;
  if (day < 365) return `${Math.floor(day / 30)}달 전`;
  return `${Math.floor(day / 365)}년 전`;
}
