"use client";

import { useState } from "react";
import { communityApi, type Board, type PostDetail } from "@/api/community";
import { failureText, toApiError } from "@/api/errors";
import { uploadDataUrl } from "@/api/real/imageUpload";
import { ImagePicker } from "@/components/community/ImagePicker";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Button } from "@/components/ui/Button";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  textareaClass,
} from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Note } from "@/components/ui/Note";
import { Switch } from "@/components/ui/Switch";
import {
  BOARD_DESC,
  BOARD_LABEL,
  BODY_MAX,
  TITLE_MAX,
} from "@/domain/community";
import {
  optionButtonClass,
  optionRowClass,
} from "../../_components/formStyles";
import { ListHead } from "../../_components/ListHead";
import { sectionClass } from "../../_components/formStyles";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";

const BOARDS: Board[] = ["USER", "DEVELOPER", "SUGGESTION"];

/** 글 올리기(editId 없음)와 수정 화면. 임시저장·팀 명의·게시판 유형 변경은 없다 */
export function PostFormScreen({
  initialBoard,
  editId,
}: {
  initialBoard: Board;
  editId?: string;
}) {
  const wt = useWt();
  const state = useLoad(
    () => (editId ? communityApi.detail(editId) : Promise.resolve(null)),
    `${editId ?? "new"}:${wt.me?.id ?? ""}`,
  );
  return (
    <>
      <LoadView state={state} retry={state.retry}>
        {(post) => <Form initialBoard={initialBoard} post={post} />}
      </LoadView>
      <Footer />
    </>
  );
}

function Form({
  initialBoard,
  post,
}: {
  initialBoard: Board;
  post: PostDetail | null;
}) {
  const wt = useWt();
  const [board, setBoard] = useState<Board>(post?.board ?? initialBoard);
  const [title, setTitle] = useState(post?.title ?? "");
  const [body, setBody] = useState(post?.body ?? "");
  const [images, setImages] = useState<string[]>(post?.images ?? []);
  const [survey, setSurvey] = useState(post?.surveyUrl ?? "");
  const [error, setError] = useState("");
  const [poll, setPoll] = useState(true);
  const [busy, setBusy] = useState(false);
  const editing = post !== null;
  // 투표가 시작된 개발자 글은 제목·본문·이미지를 바꿀 수 없다
  const locked = !!post?.editLocked;
  if (post && !post.viewerIsAuthor)
    return (
      <div className="page-wrap pt-8">
        <Note tone="wine" role="alert">
          작성자만 글을 수정할 수 있어요.
        </Note>
      </div>
    );

  const submit = async () => {
    setError("");
    if (!title.trim()) return setError("제목을 입력해 주세요.");
    setBusy(true);
    try {
      // 새로 고른 이미지(data 주소)만 올리고, 이미 올라간 이미지는 주소 그대로 보낸다
      const urls = await Promise.all(
        images.map((src) =>
          src.startsWith("data:") ? uploadDataUrl(src) : src,
        ),
      );
      const input = {
        title: title.trim(),
        body,
        images: urls,
        surveyUrl: board === "DEVELOPER" ? survey.trim() : undefined,
      };
      const saved = post
        ? await communityApi.update(post.id, input)
        : await communityApi.create(board, {
            ...input,
            ...(board === "DEVELOPER" ? { pollEnabled: poll } : {}),
          });
      wt.toast(post ? "글을 수정했어요." : "글을 올렸어요.");
      wt.go("communityPost", { id: saved.id });
    } catch (e) {
      setError(
        failureText(editing ? "수정하지" : "글을 올리지", toApiError(e)),
      );
      setBusy(false);
    }
  };

  return (
    <div className="page-wrap">
      <RouteLink
        to="community"
        params={{ board }}
        className="mt-5 inline-flex w-fit items-center gap-1 text-13 text-muted hover:text-ink"
      >
        <Icon name="chevLeft" size={16} />
        {BOARD_LABEL[board]}
      </RouteLink>
      <ListHead
        title={editing ? "글 수정" : "글 올리기"}
        desc={BOARD_DESC[board]}
      />
      <form
        className={`${sectionClass} mb-12`}
        onSubmit={(e) => {
          e.preventDefault();
          void submit();
        }}
      >
        <div className={fieldClass}>
          <span className={labelClass}>게시판</span>
          <div className={optionRowClass} role="radiogroup" aria-label="게시판">
            {BOARDS.map((b) => (
              <button
                key={b}
                type="button"
                role="radio"
                aria-checked={board === b}
                disabled={editing}
                className={`${optionButtonClass(board === b)} disabled:cursor-not-allowed disabled:opacity-60`}
                onClick={() => setBoard(b)}
              >
                {BOARD_LABEL[b]}
              </button>
            ))}
          </div>
          <p className={helpClass}>
            글을 올린 뒤에는 게시판을 바꿀 수 없어요. 개인 명의로만 올릴 수 있고
            임시저장은 없어요.
          </p>
        </div>
        {locked && (
          <Note tone="butter">
            투표가 시작되어 제목·본문·이미지는 바꿀 수 없어요. 외부 설문 링크만
            바꿀 수 있어요.
          </Note>
        )}
        <label className={fieldClass}>
          <span className={labelClass}>
            제목
            <span className={counterClass}>
              {title.length}/{TITLE_MAX}
            </span>
          </span>
          <input
            className={inputClass}
            value={title}
            maxLength={TITLE_MAX}
            disabled={locked}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="한 줄로 핵심을 적어 주세요"
          />
        </label>
        <label className={fieldClass}>
          <span className={labelClass}>
            본문 <small className="text-12 font-medium text-muted">선택</small>
            <span className={counterClass}>
              {body.length}/{BODY_MAX}
            </span>
          </span>
          <textarea
            className={`${textareaClass} min-h-[200px]`}
            value={body}
            maxLength={BODY_MAX}
            disabled={locked}
            onChange={(e) => setBody(e.target.value)}
            placeholder="자세한 내용은 상세 화면에서 보여요"
          />
        </label>
        <div className={fieldClass}>
          <span className={labelClass}>이미지 (최대 5장)</span>
          <ImagePicker
            value={images}
            onChange={setImages}
            onError={setError}
            disabled={locked}
          />
        </div>
        {board === "DEVELOPER" && (
          <label className={fieldClass}>
            <span className={labelClass}>
              외부 설문 링크{" "}
              <small className="text-12 font-medium text-muted">
                선택 · 1개
              </small>
            </span>
            <input
              className={inputClass}
              value={survey}
              maxLength={500}
              inputMode="url"
              onChange={(e) => setSurvey(e.target.value)}
              placeholder="https://"
            />
            <p className={helpClass}>
              설문 결과는 웹터가 모으지 않아요. https 주소만 넣을 수 있어요.
            </p>
          </label>
        )}
        {!editing && board === "DEVELOPER" && (
          <Switch
            on={poll}
            onChange={setPoll}
            label="‘써보고 싶나요?’ 투표 붙이기"
            desc="켜면 글에 사용 의향 투표가 붙어요. 글을 올린 뒤에는 바꿀 수 없어요."
          />
        )}
        <FieldMessage state="err">{error}</FieldMessage>
        <div className="flex gap-2">
          <Button type="submit" disabled={busy}>
            {busy ? "올리는 중" : editing ? "수정하기" : "올리기"}
          </Button>
          <Button type="button" variant="ghost" onClick={() => history.back()}>
            취소
          </Button>
        </div>
      </form>
    </div>
  );
}
