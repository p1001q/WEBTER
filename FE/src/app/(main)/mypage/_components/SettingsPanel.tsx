"use client";

import { useEffect, useId, useRef, useState, type ChangeEvent } from "react";
import {
  linkCheck,
  normalizeLink,
  PROFILE_LINK_MAX,
  trimLink,
} from "@/domain/profileLinks";
import {
  CONTACT_EMAIL_DOMAINS,
  contactEmailCheck,
  joinContactEmail,
  normalizeContactEmail,
  splitContactEmail,
} from "@/domain/contactEmail";
import { realAuth } from "@/api/auth/config";
import type { CategoryId, LinkKind } from "@/api/types";
import { AnalyticsConsentToggle } from "@/components/analytics/AnalyticsConsentToggle";
import { Avatar } from "@/components/ui/Avatar";
import { Button, buttonClass } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { boxClass } from "@/components/ui/box";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  optionalClass,
  selectClass,
} from "@/components/ui/field";
import { CATEGORIES, LINK_LABEL } from "@/domain/options";
import { DEPARTED_MEMBER_NAME, DISPLAY, POLICY } from "@/domain/policy";
import {
  IMAGE_UNREADABLE,
  handleCheck,
  fmtChangeAt,
  handleChangeInfo,
  reopenedChange,
  imageError,
  imgSize,
  msgState,
  nickCheck,
  readAsURL,
} from "@/domain/validation";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";
import {
  formClass,
  optionButtonClass,
  optionRowClass,
  sectionClass,
  sectionTitleClass,
  settingsLayoutClass,
  submitBarClass,
  twoColumnClass,
} from "../../_components/formStyles";

/** 프로필 수정: 프로필·관심 카테고리 수정, 로그인 계정, 탈퇴 */
export function SettingsPanel() {
  const wt = useWt();
  const P = useId();
  const me = wt.me!;
  const [nick, setNick] = useState(me.nick);
  const [handle, setHandle] = useState(me.handle);
  const [idHint, setIdHint] = useState(false);
  const [bio, setBio] = useState(me.bio || "");
  const [emailDraft, setEmailDraft] = useState(() =>
    splitContactEmail(me.contactEmail),
  );
  const contactEmail = joinContactEmail(emailDraft);
  const emailErr = contactEmailCheck(contactEmail);
  const [links, setLinks] = useState<[LinkKind, string][]>(
    me.links.map((l) => [...l]),
  );
  const [cats, setCats] = useState<CategoryId[]>(me.interests || []);
  const [avatarDraft, setAvatarDraft] = useState<string | null>();
  const avatar =
    avatarDraft === undefined ? (me.avatarImg ?? null) : avatarDraft;
  const avatarChanged = avatar !== (me.avatarImg ?? null);
  const [avErr, setAvErr] = useState("");
  const [readingAvatar, setReadingAvatar] = useState(false);
  const [saving, setSaving] = useState(false);
  /** 사진 읽기 순번. 새로 고르거나 되돌리면 올려서 늦게 끝난 이전 읽기를 버린다 */
  const avatarRun = useRef(0);
  const hc = handleCheck(handle, wt.takenHandles, me.handle, {
    required: true,
  });
  const nc =
    nick === me.nick
      ? { state: "ok" as const, msg: "현재 닉네임이에요." }
      : nickCheck(nick, { required: true });
  // 서버가 준 변경 한도(실제 로그인). 목업은 같은 모양으로 계산한다
  const stored =
    me.usernameChange ?? handleChangeInfo(me.handleChanges, DISPLAY.demoToday);
  // 실제 로그인에서는 다음 변경 가능 시각이 지나면(진입 시 이미 지났거나 화면을 열어 둔 채 도달) 잠금을 푼다.
  // 목업은 가상의 날짜로 계산하므로 실제 시각으로 풀지 않는다
  const [now, setNow] = useState(() => Date.now());
  const hs = realAuth ? reopenedChange(stored, now) : stored;
  const lockedUntil = stored.remaining === 0 ? stored.nextChangeAt : null;
  useEffect(() => {
    if (!realAuth || !lockedUntil) return;
    const wait = Date.parse(lockedUntil) - Date.now();
    if (wait <= 0) return;
    // setTimeout 상한(약 24.8일)을 넘지 않게 나눠서 기다린다
    const t = setTimeout(() => setNow(Date.now()), Math.min(wait, 2 ** 31 - 1));
    return () => clearTimeout(t);
  }, [lockedUntil, now]);
  const handleLocked = hs.remaining === 0;
  const dirty =
    nick !== me.nick ||
    handle !== me.handle ||
    bio !== (me.bio || "") ||
    normalizeContactEmail(contactEmail) !==
      normalizeContactEmail(me.contactEmail) ||
    JSON.stringify(links.filter((l) => trimLink(l[1]))) !==
      JSON.stringify(me.links) ||
    JSON.stringify(cats) !== JSON.stringify(me.interests || []) ||
    avatarChanged;
  const linkErrs = links.map(([k, u]) => linkCheck(k, u));
  const nextLinkKind = (Object.keys(LINK_LABEL) as LinkKind[]).find(
    (kind) => !links.some(([selected]) => selected === kind),
  );
  // 서버는 같은 종류의 링크를 하나만 저장한다
  const dupKind =
    realAuth &&
    new Set(links.filter((l) => trimLink(l[1])).map((l) => l[0])).size <
      links.filter((l) => trimLink(l[1])).length;
  const ok =
    hc.state === "ok" &&
    nc.state === "ok" &&
    linkErrs.every((e) => !e) &&
    !emailErr &&
    !dupKind;
  const pickAvatar = async (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0];
    e.target.value = "";
    if (!f) return;
    const run = ++avatarRun.current;
    const err = imageError(f);
    if (err) {
      setAvErr(err);
      setReadingAvatar(false);
      return;
    }
    setAvErr("");
    setReadingAvatar(true);
    const url = await readAsURL(f, { square: true });
    const readable = url && (await imgSize(url))[0] > 0;
    if (avatarRun.current !== run) return;
    setReadingAvatar(false);
    if (readable) setAvatarDraft(url);
    else setAvErr(IMAGE_UNREADABLE);
  };
  const tog = (c: CategoryId) =>
    setCats(
      cats.includes(c)
        ? cats.filter((x) => x !== c)
        : cats.length >= POLICY.maxCategories
          ? cats
          : [...cats, c],
    );
  const reset = () => {
    setNick(me.nick);
    setHandle(me.handle);
    setBio(me.bio || "");
    setEmailDraft(splitContactEmail(me.contactEmail));
    setLinks(me.links.map((l) => [...l]));
    setCats(me.interests || []);
    setAvatarDraft(undefined);
    setAvErr("");
    setReadingAvatar(false);
    avatarRun.current++;
  };
  const save = async () => {
    setSaving(true);
    const sent = links
      .filter((l) => trimLink(l[1]))
      .map(([k, u]): [LinkKind, string] => [
        k,
        realAuth ? normalizeLink(u) : u,
      ]);
    const saved = await wt.updateMe({
      nick,
      handle,
      bio,
      contactEmail: normalizeContactEmail(contactEmail),
      links: sent,
      interests: cats,
      ...(avatarChanged && { avatarImg: avatar }),
    });
    if (saved) setAvatarDraft(undefined);
    // 서버가 정리한 주소로 입력칸을 맞춰 저장 직후 "변경 사항 있음"이 남지 않게 한다
    if (saved && realAuth) {
      // 저장을 기다리는 동안 새로 편집한 값은 덮어쓰지 않는다.
      setLinks((current) =>
        JSON.stringify(current) === JSON.stringify(links)
          ? saved.links.map((l) => [...l])
          : current,
      );
    }
    setSaving(false);
  };
  const errBorder = (s: Parameters<typeof msgState>[0]) =>
    msgState(s) === "err" ? "border-wine!" : "";
  return (
    <div className={settingsLayoutClass} data-component="settings">
      <div className={formClass}>
        <div className={sectionClass}>
          <h2 className={sectionTitleClass}>프로필</h2>
          <div className="flex items-center gap-4">
            <Avatar user={{ ...me, avatarImg: avatar }} size={72} />
            <div className="flex flex-col gap-1.5">
              <div className="flex gap-2">
                <label
                  className={cx(
                    buttonClass({ variant: "ghost", size: "sm" }),
                    saving ? "cursor-not-allowed opacity-50" : "cursor-pointer",
                  )}
                >
                  사진 변경
                  <input
                    type="file"
                    accept={POLICY.imageTypes.join(",")}
                    className="sr-only"
                    disabled={saving}
                    onChange={pickAvatar}
                  />
                </label>
                {avatar && (
                  <Button
                    variant="text"
                    size="sm"
                    disabled={saving}
                    onClick={() => {
                      avatarRun.current++;
                      setAvatarDraft(null);
                      setReadingAvatar(false);
                      setAvErr("");
                    }}
                  >
                    기본 사진으로
                  </Button>
                )}
              </div>
              {avErr ? (
                <FieldMessage state="err">{avErr}</FieldMessage>
              ) : (
                <span className={helpClass}>
                  JPG·PNG·WebP, {POLICY.imageSelectMaxMB}MB 이하
                </span>
              )}
            </div>
          </div>
          <div className={twoColumnClass}>
            <div className={fieldClass}>
              <label className={labelClass} htmlFor={P + "set-nick"}>
                닉네임
                <span className={counterClass}>
                  {nick === me.nick && nick.length > POLICY.nickMax
                    ? `${nick.length}글자 · 기존 닉네임`
                    : `${nick.length}/${POLICY.nickMax}`}
                </span>
              </label>
              <input
                id={P + "set-nick"}
                className={cx(inputClass, errBorder(nc.state))}
                value={nick}
                maxLength={POLICY.nickMax}
                onChange={(e) => setNick(e.target.value)}
              />
              {nick === me.nick && nick.length > POLICY.nickMax && (
                <FieldMessage state="idle">
                  기존 닉네임은 유지할 수 있어요. 변경할 때는 공백 포함{" "}
                  {POLICY.nickMax}글자까지 입력해 주세요.
                </FieldMessage>
              )}
              {nc.state !== "ok" && (
                <FieldMessage state={msgState(nc.state)}>{nc.msg}</FieldMessage>
              )}
            </div>
            <div className={fieldClass}>
              <label className={labelClass} htmlFor={P + "set-id"}>
                아이디
                <span className={counterClass}>
                  {handle.length}/{POLICY.idMax}
                </span>
              </label>
              <div className="relative">
                <input
                  id={P + "set-id"}
                  className={cx(inputClass, "font-mono", errBorder(hc.state))}
                  value={handle}
                  disabled={handleLocked}
                  onChange={(e) => setHandle(e.target.value.toLowerCase())}
                  onFocus={() => setIdHint(true)}
                  onBlur={() => setIdHint(false)}
                />
                {/* 입력칸을 누르면 위쪽으로 살며시 떠올랐다가, 벗어나면 다시 사라지는 안내 */}
                <span
                  role="note"
                  data-component="handle-change-note"
                  className={cx(
                    "pointer-events-none absolute right-0 bottom-[calc(100%+8px)] left-0 z-10 rounded-md border border-border bg-card px-3.5 py-2.5 text-[12.5px] leading-[1.6] whitespace-pre-line text-text-2 shadow-pop transition-[opacity,translate] duration-200 ease-out",
                    idHint
                      ? "translate-y-0 opacity-100"
                      : "translate-y-1.5 opacity-0",
                  )}
                >
                  {handleLocked
                    ? `아이디는 ${POLICY.handleChangeDays}일 안에 ${POLICY.handleChangeMax}번까지 바꿀 수 있어요. 변경 횟수를 모두 썼어요.${hs.nextChangeAt ? `\n${fmtChangeAt(hs.nextChangeAt)} 이후에 다시 바꿀 수 있어요.` : ""}`
                    : `아이디는 ${POLICY.handleChangeDays}일 안에 ${POLICY.handleChangeMax}번까지 바꿀 수 있어요. (남은 횟수 ${hs.remaining}번)${handle.toLowerCase() !== me.handle.toLowerCase() ? ` 저장하면 ${hs.remaining - 1}번이 남아요.` : ""}\n대문자는 소문자로 바뀌어요.`}
                </span>
              </div>
              {handle !== me.handle && (
                <FieldMessage state={msgState(hc.state)}>{hc.msg}</FieldMessage>
              )}
              {handleLocked && (
                <span className={helpClass}>
                  변경 횟수를 모두 썼어요.
                  {hs.nextChangeAt
                    ? ` ${fmtChangeAt(hs.nextChangeAt)} 이후에 다시 바꿀 수 있어요.`
                    : ""}
                </span>
              )}
            </div>
          </div>
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "set-bio"}>
              한 줄 소개 <span className={optionalClass}>선택</span>
              <span className={counterClass}>{bio.length}/80</span>
            </label>
            <input
              id={P + "set-bio"}
              className={inputClass}
              maxLength={80}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
            />
          </div>
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "set-email"}>
              연락 이메일 <span className={optionalClass}>선택</span>
            </label>
            <div
              role="group"
              aria-label="연락 이메일"
              className="grid grid-cols-[1fr_auto_140px] gap-2"
            >
              <input
                id={P + "set-email"}
                className={cx(inputClass, emailErr && "border-wine!")}
                aria-label="이메일 앞부분"
                aria-invalid={!!emailErr}
                autoComplete="off"
                inputMode="email"
                spellCheck={false}
                value={emailDraft.local}
                onChange={(e) =>
                  setEmailDraft({ ...emailDraft, local: e.target.value })
                }
              />
              <span className="self-center text-muted" aria-hidden>
                @
              </span>
              <select
                className={selectClass}
                aria-label="이메일 도메인"
                value={emailDraft.domain}
                onChange={(e) =>
                  setEmailDraft({ ...emailDraft, domain: e.target.value })
                }
              >
                {CONTACT_EMAIL_DOMAINS.map((d) => (
                  <option key={d} value={d}>
                    {d}
                  </option>
                ))}
                <option value="custom">직접 입력</option>
              </select>
              {emailDraft.domain === "custom" && (
                <input
                  className={cx(
                    inputClass,
                    "col-span-3",
                    emailErr && "border-wine!",
                  )}
                  aria-label="도메인 직접 입력"
                  aria-invalid={!!emailErr}
                  autoComplete="off"
                  spellCheck={false}
                  placeholder="example.com"
                  value={emailDraft.customDomain}
                  onChange={(e) =>
                    setEmailDraft({
                      ...emailDraft,
                      customDomain: e.target.value,
                    })
                  }
                />
              )}
            </div>
            {emailErr ? (
              <FieldMessage state="err">{emailErr}</FieldMessage>
            ) : (
              <span className={helpClass}>
                입력하면 프로필을 보는 누구에게나 공개돼요. 로그인 이메일과는
                별개예요.
              </span>
            )}
          </div>
          <div className={fieldClass}>
            <span className={labelClass}>
              외부 링크 <span className={optionalClass}>선택</span>
            </span>
            {links.map(([k, url], i) => (
              <div key={i} className="flex flex-col gap-1.5">
                <div
                  role="group"
                  aria-label={`외부 링크 ${i + 1}`}
                  className="grid grid-cols-[140px_1fr_auto] gap-2"
                >
                  <select
                    className={selectClass}
                    aria-label="링크 종류"
                    value={k}
                    onChange={(e) =>
                      setLinks(
                        links.map((l, j) =>
                          j === i ? [e.target.value as LinkKind, l[1]] : l,
                        ),
                      )
                    }
                  >
                    {Object.entries(LINK_LABEL).map(([v, l]) => (
                      <option key={v} value={v}>
                        {l}
                      </option>
                    ))}
                  </select>
                  <input
                    className={cx(inputClass, linkErrs[i] && "border-wine!")}
                    aria-label="링크 주소"
                    maxLength={PROFILE_LINK_MAX}
                    aria-invalid={!!linkErrs[i]}
                    value={url}
                    onChange={(e) =>
                      setLinks(
                        links.map((l, j) =>
                          j === i ? [l[0], e.target.value] : l,
                        ),
                      )
                    }
                  />
                  <IconButton
                    aria-label="링크 삭제"
                    onClick={() => setLinks(links.filter((_, j) => j !== i))}
                  >
                    <Icon name="close" size={16} />
                  </IconButton>
                </div>
                {linkErrs[i] && (
                  <FieldMessage state="err">{linkErrs[i]}</FieldMessage>
                )}
              </div>
            ))}
            {dupKind && (
              <FieldMessage state="err">
                같은 종류의 링크는 하나만 저장할 수 있어요.
              </FieldMessage>
            )}
            {links.length < POLICY.maxProfileLinks && nextLinkKind && (
              <Button
                variant="ghost"
                size="sm"
                className="self-start"
                onClick={() => setLinks([...links, [nextLinkKind, ""]])}
              >
                <Icon name="plus" size={14} />
                링크 추가
              </Button>
            )}
          </div>
        </div>
        <div className={sectionClass}>
          <h2 className={sectionTitleClass}>
            관심 카테고리 <small>최대 {POLICY.maxCategories}개</small>
          </h2>
          <div className={optionRowClass}>
            {CATEGORIES.map((c) => (
              <button
                key={c.id}
                type="button"
                className={optionButtonClass(cats.includes(c.id))}
                aria-pressed={cats.includes(c.id)}
                disabled={
                  !cats.includes(c.id) && cats.length >= POLICY.maxCategories
                }
                onClick={() => tog(c.id)}
              >
                {c.label}
              </button>
            ))}
          </div>
        </div>
        <div className={submitBarClass}>
          <span className={helpClass}>
            {dirty ? "저장하지 않은 변경 사항이 있어요." : "변경 사항 없음"}
          </span>
          <Button
            variant="ghost"
            disabled={saving || (!dirty && !readingAvatar)}
            onClick={reset}
          >
            되돌리기
          </Button>
          <Button
            disabled={!dirty || !ok || saving || readingAvatar}
            onClick={save}
          >
            저장
          </Button>
        </div>
      </div>
      <aside className="flex flex-col gap-3">
        <div className={`${boxClass} relative flex flex-col gap-2 p-5`}>
          <b>로그인 계정</b>
          <span className={helpClass}>
            {me.email ? `Google · ${me.email} (비공개)` : "Google 계정"}
          </span>
          <button
            type="button"
            className="absolute top-4 right-5 inline-flex items-center gap-1 text-13 font-medium text-muted underline underline-offset-[3px] hover:text-[#c2332f]"
            onClick={() => wt.logout()}
          >
            <Icon name="logout" size={14} />
            로그아웃
          </button>
        </div>
        <div className={`${boxClass} flex flex-col gap-2.5 p-5`}>
          <b>분석 동의</b>
          <AnalyticsConsentToggle />
        </div>
        <WithdrawSection />
      </aside>
    </div>
  );
}

/** 회원 탈퇴: 평소에는 글자 하나로만 보이고, 누르면 안내가 펼쳐지며 그 아래에 탈퇴하기가 놓인다 */
function WithdrawSection() {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const id = useId();
  return (
    <div className="px-[21px]" data-component="withdraw-info">
      <button
        type="button"
        className="inline-flex items-center gap-1 text-13 text-muted hover:text-ink"
        aria-expanded={open}
        aria-controls={id}
        onClick={() => setOpen((v) => !v)}
      >
        회원 탈퇴
        <Icon
          name="chevDown"
          size={14}
          className={cx(
            "transition-transform duration-200",
            open && "rotate-180",
          )}
        />
      </button>
      <div
        id={id}
        className={cx(
          "grid transition-[grid-template-rows,opacity] duration-300 ease-[cubic-bezier(0.2,0.8,0.2,1)]",
          open ? "grid-rows-[1fr] opacity-100" : "grid-rows-[0fr] opacity-0",
        )}
        inert={!open}
      >
        <div className="min-h-0 overflow-hidden">
          <ul className="m-0 mt-3 list-disc pl-[18px] text-13 leading-[1.8] text-text-2">
            <li>
              내 개인 서비스와 컬렉션은 삭제돼요. 속한 팀에서는 소속만 빠지고 팀
              서비스와 컬렉션은 남아요. 마지막 소유자인 팀이 있으면 다른
              소유자를 지정하거나 팀을 삭제한 뒤 탈퇴할 수 있어요.
            </li>
            <li>
              남아 있는 서비스에 작성한 리뷰와 댓글은 “{DEPARTED_MEMBER_NAME}”
              이름으로 남아요.
            </li>
            <li>저장 기록은 삭제돼요.</li>
          </ul>
          <button
            type="button"
            className="mt-3 text-13 font-semibold text-wine underline underline-offset-[3px]"
            onClick={() => wt.setModal({ type: "withdraw" })}
          >
            탈퇴하기
          </button>
        </div>
      </div>
    </div>
  );
}
