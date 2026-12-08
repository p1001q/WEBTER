import { SafeImg } from "./SafeImg";

const base =
  "inline-grid shrink-0 place-items-center overflow-hidden rounded-md border border-ink/6 bg-navy-50 font-bold text-navy";

/** 팀 이미지. 이미지가 없거나 제재된 팀이면 이름의 첫 글자를 보여 준다 */
export function TeamAvatar({
  team,
  size = 32,
}: {
  team: { name: string; avatarUrl: string | null };
  size?: number;
}) {
  const initial = (
    <span style={{ fontSize: Math.round(size * 0.42) }}>
      {team.name.trim()[0] ?? "팀"}
    </span>
  );
  return (
    <span className={base} style={{ width: size, height: size }}>
      {team.avatarUrl ? (
        <SafeImg
          src={team.avatarUrl}
          sizes={`${size}px`}
          className="size-full object-cover"
          fallback={initial}
        />
      ) : (
        initial
      )}
    </span>
  );
}
