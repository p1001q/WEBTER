"use client";

import {
  useId,
  useRef,
  useState,
  type ChangeEvent,
  type PointerEvent,
} from "react";
import { realAuth } from "@/api/auth/config";
import { collectionApi } from "@/api/collections";
import type {
  CollectionDetail,
  CollectionOwnership,
} from "@/api/collectionTypes";
import { failureText, toApiError } from "@/api/errors";
import { uploadDataUrl } from "@/api/real/imageUpload";
import type { Service } from "@/api/types";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Restricted } from "@/components/layout/Restricted";
import { Button, buttonClass } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Note } from "@/components/ui/Note";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { SafeImg } from "@/components/ui/SafeImg";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  optionalClass,
  requiredMarkClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { COLLECTION_LIMITS } from "@/domain/collectionTree";
import { POLICY } from "@/domain/policy";
import { canManageTeam } from "@/domain/team";
import {
  IMAGE_UNREADABLE,
  imageError,
  imgSize,
  readAsURL,
} from "@/domain/validation";
import { cx } from "@/lib/cx";
import {
  COVER_BG,
  bakeCover,
  movePos,
  type CoverFit,
  type CoverPos,
} from "@/lib/coverAdjust";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { AddServicePanel } from "./AddServicePanel";
import {
  formClass,
  sectionClass,
  submitBarClass,
} from "../../_components/formStyles";

/** 컬렉션 작성·수정. 만든 뒤 서비스를 담고, 서비스를 1개 이상 담으면 공개로 바꿀 수 있다 */
export function CollectionFormScreen({ id }: { id?: string }) {
  const wt = useWt();
  const state = useLoad(
    () => (id ? collectionApi.get(id) : Promise.resolve(null)),
    id ?? "new",
  );
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="컬렉션을 찾을 수 없어요"
        notFoundDesc="삭제되었거나 볼 수 없는 컬렉션이에요."
      >
        {(c) =>
          id && !c?.manage ? (
            <Restricted
              title="수정 권한이 없어요"
              desc="개인 컬렉션은 만든 사람이, 팀 컬렉션은 팀 소유자·팀 관리자가 수정할 수 있어요."
            />
          ) : (
            <Form
              c={c}
              onDone={(next) => wt.go("collection", { id: next.id })}
            />
          )
        }
      </LoadView>
      <Footer />
    </>
  );
}

function Form({
  c,
  onDone,
}: {
  c: CollectionDetail | null;
  onDone: (c: CollectionDetail) => void;
}) {
  const wt = useWt();
  const P = useId();
  const [title, setTitle] = useState(c?.title ?? "");
  const [summary, setSummary] = useState(c?.summary ?? "");
  const [description, setDescription] = useState(c?.description ?? "");
  const [cover, setCover] = useState<string | null>(c?.coverImageUrl ?? null);
  const [coverErr, setCoverErr] = useState("");
  // 대표 이미지 조정: 맞춤 방식·위치. 바꾸면 저장할 때 16:7 이미지로 새로 만들어 올린다
  const [fit, setFit] = useState<CoverFit>("cover");
  const [pos, setPos] = useState<CoverPos>({ x: 0.5, y: 0.5 });
  const [adjusting, setAdjusting] = useState(false);
  const [adjusted, setAdjusted] = useState(false);
  const [nat, setNat] = useState<{ w: number; h: number } | null>(null);
  const coverBox = useRef<HTMLDivElement>(null);
  const drag = useRef<{ x: number; y: number } | null>(null);
  const [owner, setOwner] = useState("me");
  const [staged, setStaged] = useState<Service[]>([]);
  const [touched, setTouched] = useState(false);
  const [saving, setSaving] = useState(false);
  const sending = useRef(false);
  const teams = wt.myTeams.filter((t) => canManageTeam(t.role));
  const titleErr = !title.trim() ? "제목을 입력해 주세요." : null;
  const summaryErr = !summary.trim() ? "한 줄 소개를 입력해 주세요." : null;
  const ok = !titleErr && !summaryErr;

  const pickCover = async (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0];
    e.target.value = "";
    if (!f) return;
    const err = imageError(f);
    if (err) return setCoverErr(err);
    const url = await readAsURL(f);
    const [w, h] = url ? await imgSize(url) : [0, 0];
    if (url && w > 0) {
      setCoverErr("");
      setCover(url);
      setNat({ w, h });
      setFit("cover");
      setPos({ x: 0.5, y: 0.5 });
      setAdjusting(false);
      setAdjusted(false);
    } else setCoverErr(IMAGE_UNREADABLE);
  };

  /** 이미 올라간 이미지를 조정할 때 필요한 원본 크기를 읽는다 */
  const startAdjust = async () => {
    if (adjusting) return setAdjusting(false);
    if (!nat && cover) {
      const [w, h] = await imgSize(cover);
      if (!w) return setCoverErr(IMAGE_UNREADABLE);
      setNat({ w, h });
    }
    setAdjusting(true);
  };
  const onDown = (e: PointerEvent<HTMLDivElement>) => {
    if (!adjusting || fit !== "cover") return;
    drag.current = { x: e.clientX, y: e.clientY };
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const onMove = (e: PointerEvent<HTMLDivElement>) => {
    const d = drag.current;
    const box = coverBox.current;
    if (!d || !nat || !box) return;
    const r = box.getBoundingClientRect();
    const dx = e.clientX - d.x;
    const dy = e.clientY - d.y;
    drag.current = { x: e.clientX, y: e.clientY };
    setPos((p) => movePos(p, dx, dy, nat, { w: r.width, h: r.height }));
    setAdjusted(true);
  };
  const onUp = () => {
    drag.current = null;
  };

  const submit = async () => {
    setTouched(true);
    if (!ok || sending.current) return;
    sending.current = true;
    setSaving(true);
    try {
      const source =
        cover && adjusted ? await bakeCover(cover, fit, pos) : cover;
      const coverImageUrl =
        realAuth && source?.startsWith("data:")
          ? await uploadDataUrl(source)
          : source;
      const fields = {
        title: title.trim(),
        summary: summary.trim(),
        description,
        coverImageUrl,
      };
      const ownership: CollectionOwnership =
        owner === "me" ? { type: "PERSONAL" } : { type: "TEAM", teamId: owner };
      const saved = c
        ? await collectionApi.update(c.id, fields)
        : await collectionApi.create({
            ...fields,
            visibility: "PRIVATE",
            ownership,
          });
      let failed = 0;
      for (const s of c ? [] : staged) {
        try {
          await collectionApi.addItem(saved.id, {
            serviceId: s.id,
            nodeId: null,
          });
        } catch {
          failed += 1;
        }
      }
      if (failed > 0)
        wt.toast(
          `컬렉션은 만들었지만 서비스 ${failed}개를 담지 못했어요. 컬렉션 화면에서 다시 담아 주세요.`,
          { err: true },
        );
      else wt.toast(c ? "컬렉션을 저장했어요." : "컬렉션을 만들었어요.");
      onDone(saved);
    } catch (e) {
      wt.toast(
        failureText(c ? "컬렉션을 저장하지" : "컬렉션을 만들지", toApiError(e)),
        { err: true },
      );
    } finally {
      sending.current = false;
      setSaving(false);
    }
  };

  return (
    <div className="page-wrap">
      <ListHead
        title={c ? "컬렉션 수정" : "컬렉션 만들기"}
        desc="목적과 주제로 서비스를 묶어 소개해 보세요."
      />
      <div className={formClass}>
        <div className={sectionClass}>
          <div className={fieldClass}>
            <span className={labelClass}>
              대표 이미지 <span className={optionalClass}>선택</span>
            </span>
            <div className="flex items-center gap-3">
              <div
                ref={coverBox}
                className={cx(
                  "relative aspect-[16/7] w-[260px] touch-none overflow-hidden rounded-md border border-border bg-navy-50 select-none",
                  adjusting && fit === "cover" && "cursor-grab",
                  adjusting && "ring-2 ring-navy/40",
                )}
                style={
                  fit === "contain" && cover
                    ? { background: COVER_BG }
                    : undefined
                }
                onPointerDown={onDown}
                onPointerMove={onMove}
                onPointerUp={onUp}
                onPointerCancel={onUp}
              >
                {cover && (
                  <SafeImg
                    src={cover}
                    className="size-full"
                    style={{
                      objectFit: fit,
                      objectPosition: `${pos.x * 100}% ${pos.y * 100}%`,
                      pointerEvents: "none",
                    }}
                    fallback={null}
                  />
                )}
                {cover && (
                  <div
                    className="absolute top-1.5 right-1.5"
                    onPointerDown={(e) => e.stopPropagation()}
                  >
                    <SegmentedControl
                      label="대표 이미지 맞춤"
                      value={fit}
                      onChange={(v) => {
                        setFit(v);
                        setAdjusted(true);
                        if (v === "contain") setAdjusting(false);
                      }}
                      options={[
                        ["cover", "꽉 채우기"],
                        ["contain", "전체 보이기"],
                      ]}
                    />
                  </div>
                )}
                {adjusting && fit === "cover" && (
                  <span className="pointer-events-none absolute bottom-1.5 left-1.5 rounded-pill bg-ink/60 px-2 py-0.5 text-11 text-white">
                    드래그해서 위치를 옮겨요
                  </span>
                )}
              </div>
              <div className="flex flex-col gap-1.5">
                <div className="flex items-center gap-2">
                  <label
                    className={cx(
                      buttonClass({ variant: "ghost", size: "sm" }),
                      saving
                        ? "cursor-not-allowed opacity-50"
                        : "cursor-pointer",
                    )}
                  >
                    이미지 선택
                    <input
                      type="file"
                      accept={POLICY.imageTypes.join(",")}
                      className="sr-only"
                      disabled={saving}
                      onChange={pickCover}
                    />
                  </label>
                  {cover && (
                    <IconButton
                      shape="square"
                      className={cx(
                        "rounded-full!",
                        adjusting && "border-navy! bg-navy-50!",
                      )}
                      aria-label={
                        fit === "contain"
                          ? "전체 보이기에서는 위치를 옮길 수 없어요"
                          : "위치 조정"
                      }
                      aria-pressed={adjusting}
                      disabled={saving || fit === "contain"}
                      onClick={() => void startAdjust()}
                    >
                      <Icon name="move" size={18} />
                    </IconButton>
                  )}
                </div>
                {cover && (
                  <Button
                    variant="text"
                    size="sm"
                    onClick={() => {
                      setCover(null);
                      setNat(null);
                      setFit("cover");
                      setPos({ x: 0.5, y: 0.5 });
                      setAdjusting(false);
                      setAdjusted(false);
                    }}
                  >
                    기본 이미지로
                  </Button>
                )}
              </div>
            </div>
            {coverErr ? (
              <FieldMessage state="err">{coverErr}</FieldMessage>
            ) : (
              <span className={helpClass}>
                JPG·PNG·WebP, {POLICY.imageSelectMaxMB}MB 이하.
              </span>
            )}
          </div>
          {!c && (
            <div className={fieldClass}>
              <label className={labelClass} htmlFor={P + "own"}>
                만드는 주체
              </label>
              <select
                id={P + "own"}
                className={selectClass}
                value={owner}
                onChange={(e) => setOwner(e.target.value)}
              >
                <option value="me">개인 컬렉션</option>
                {teams.map((t) => (
                  <option key={t.id} value={t.id}>
                    팀 · {t.name}
                  </option>
                ))}
              </select>
              <span className={helpClass}>
                컬렉션은 하루에 50개까지 만들 수 있어요. 팀 컬렉션은 팀
                소유자·팀 관리자만 만들 수 있고, 만든 뒤에는 소유 주체를 바꿀 수
                없어요.
              </span>
            </div>
          )}
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "t"}>
              제목 <span className={requiredMarkClass}>*</span>
              <span className={counterClass}>
                {title.length}/{COLLECTION_LIMITS.title}
              </span>
            </label>
            <input
              id={P + "t"}
              className={cx(inputClass, touched && titleErr && "border-wine!")}
              maxLength={COLLECTION_LIMITS.title}
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
            {touched && titleErr && (
              <FieldMessage state="err">{titleErr}</FieldMessage>
            )}
          </div>
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "s"}>
              한 줄 소개 <span className={requiredMarkClass}>*</span>
              <span className={counterClass}>
                {summary.length}/{COLLECTION_LIMITS.summary}
              </span>
            </label>
            <input
              id={P + "s"}
              className={cx(
                inputClass,
                touched && summaryErr && "border-wine!",
              )}
              maxLength={COLLECTION_LIMITS.summary}
              value={summary}
              onChange={(e) => setSummary(e.target.value)}
            />
            {touched && summaryErr && (
              <FieldMessage state="err">{summaryErr}</FieldMessage>
            )}
          </div>
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "d"}>
              상세 설명 <span className={optionalClass}>선택 · 마크다운</span>
              <span className={counterClass}>
                {description.length}/{COLLECTION_LIMITS.description}
              </span>
            </label>
            <textarea
              id={P + "d"}
              className={textareaClass}
              maxLength={COLLECTION_LIMITS.description}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          {!c && (
            <div className={fieldClass}>
              <span className={labelClass}>
                담을 서비스 <span className={optionalClass}>선택</span>
                <span className={counterClass}>
                  {staged.length}/{COLLECTION_LIMITS.items}
                </span>
              </span>
              <AddServicePanel
                taken={new Set(staged.map((s) => s.id))}
                onAdd={async (_id, service) => {
                  if (staged.length >= COLLECTION_LIMITS.items) {
                    wt.toast(
                      `서비스는 ${COLLECTION_LIMITS.items}개까지 담을 수 있어요.`,
                      { err: true },
                    );
                    return false;
                  }
                  setStaged((l) => [...l, service]);
                  return true;
                }}
              />
              {staged.length > 0 && (
                <ul
                  className="m-0 flex list-none flex-col gap-1.5 p-0"
                  aria-label="담을 서비스 목록"
                >
                  {staged.map((s) => (
                    <li
                      key={s.id}
                      className="flex items-center gap-2 rounded-md border border-border px-3 py-1.5 text-14"
                    >
                      <b className="min-w-0 flex-1 truncate">{s.name}</b>
                      <Button
                        size="sm"
                        variant="text"
                        disabled={saving}
                        aria-label={`${s.name} 빼기`}
                        onClick={() =>
                          setStaged((l) => l.filter((x) => x.id !== s.id))
                        }
                      >
                        빼기
                      </Button>
                    </li>
                  ))}
                </ul>
              )}
              <span className={helpClass}>
                만들 때 함께 담을 서비스를 골라요. 만든 뒤에도 더 담을 수
                있어요.
              </span>
            </div>
          )}
          {!c && (
            <Note>
              처음에는 비공개로 만들어져요. 서비스를 1개 이상 담은 뒤 공개로
              바꿀 수 있어요.
            </Note>
          )}
        </div>
        <div className={submitBarClass}>
          <Button disabled={saving || (touched && !ok)} onClick={submit}>
            {saving ? "저장 중…" : c ? "저장" : "컬렉션 만들기"}
          </Button>
        </div>
      </div>
    </div>
  );
}
