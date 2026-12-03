import type { PostAuthor } from "@/api/community";
import { RouteLink } from "@/components/ui/RouteLink";
import { SafeImg } from "@/components/ui/SafeImg";

/** 작성자 이름과 사진. 운영 조치로 비공개된 프로필은 이름만 가리고 링크하지 않는다 */
export function AuthorChip({
  author,
  size = 22,
}: {
  author: PostAuthor;
  size?: number;
}) {
  const initial = author.nickname.slice(0, 1);
  const face = (
    <span
      className="inline-grid shrink-0 place-items-center overflow-hidden rounded-full border border-ink/6 bg-light font-bold text-ink"
      style={{ width: size, height: size, fontSize: Math.round(size * 0.45) }}
    >
      {author.avatarUrl ? (
        <SafeImg
          src={author.avatarUrl}
          className="size-full object-cover"
          fallback={initial}
        />
      ) : (
        initial
      )}
    </span>
  );
  const inner = (
    <>
      {face}
      <span className="truncate">{author.nickname}</span>
    </>
  );
  const cls = "inline-flex min-w-0 items-center gap-1.5 text-13 text-text-2";
  if (author.moderated || !author.handle)
    return <span className={cls}>{inner}</span>;
  return (
    <RouteLink
      to="profile"
      params={{ id: author.id }}
      className={`${cls} hover:underline`}
    >
      {inner}
    </RouteLink>
  );
}
