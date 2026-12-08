"use client";

import { useId, useRef, useState, type ChangeEvent } from "react";
import { realAuth } from "@/api/auth/config";
import { failureText, toApiError } from "@/api/errors";
import { uploadDataUrl } from "@/api/real/imageUpload";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import type { LinkKind } from "@/api/types";
import { Button, buttonClass } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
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
import {
  CONTACT_EMAIL_DOMAINS,
  contactEmailCheck,
  joinContactEmail,
  normalizeContactEmail,
  splitContactEmail,
} from "@/domain/contactEmail";
import { LINK_LABEL } from "@/domain/options";
import { POLICY } from "@/domain/policy";
import {
  linkCheck,
  normalizeLink,
  PROFILE_LINK_MAX,
  trimLink,
} from "@/domain/profileLinks";
import { TEAM_LIMITS, teamNameCheck } from "@/domain/team";
import {
  IMAGE_UNREADABLE,
  handleCheck,
  imageError,
  imgSize,
  readAsURL,
} from "@/domain/validation";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";
import {
  formClass,
  sectionClass,
  sectionTitleClass,
  submitBarClass,
} from "../../_components/formStyles";

/**
 * 팀 만들기·정보 수정 입력. 외부 링크와 연락 이메일은 개인 프로필과 같은 규칙(`domain/profileLinks`, `domain/contactEmail`)이다.
 * 만들 때만 공개 아이디를 입력한다(바꾸는 일은 팀 소유자의 팀 관리에서 한다).
 */
export function TeamForm({
  team,
  onSaved,
}: {
  /** 있으면 수정, 없으면 새 팀 만들기 */
  team?: TeamDetail;
  onSaved: (team: TeamDetail) => void;
}) {
  const wt = useWt();
  const P = useId();
  const editing = !!team;
  const [name, setName] = useState(team?.name ?? "");
  const [handle, setHandle] = useState("");
  const [handleTaken, setHandleTaken] = useState(false);
  const [bio, setBio] = useState(team?.bio ?? "");
  const [avatar, setAvatar] = useState<string | null>(team?.avatarUrl ?? null);
  const [avErr, setAvErr] = useState("");
  const [links, setLinks] = useState<[LinkKind, string][]>(() =>
    (team?.links ?? []).flatMap(({ kind, url }) =>
      kind in LINK_LABEL ? [[kind as LinkKind, url] as [LinkKind, string]] : [],
    ),
  );
  const [email, setEmail] = useState(() =>
    splitContactEmail(team?.contactEmail),
  );
  const [touched, setTouched] = useState(false);
  const [saving, setSaving] = useState(false);
  const submitting = useRef(false);

  const nameErr = teamNameCheck(name);
  const handleState = handleCheck(handle.toLowerCase(), [], undefined, {
    required: true,
  });
  const contactEmail = joinContactEmail(email);
  const emailErr = contactEmailCheck(contactEmail);
  const linkErrs = links.map(([k, u]) => linkCheck(k, u));
  const filled = links.filter((l) => trimLink(l[1]));
  const dupKind = new Set(filled.map((l) => l[0])).size < filled.length;
  const nextKind = (Object.keys(LINK_LABEL) as LinkKind[]).find(
    (k) => !links.some(([selected]) => selected === k),
  );
  const ok =
    !nameErr &&
    (editing || (handleState.state === "ok" && !handleTaken)) &&
    bio.length <= TEAM_LIMITS.bioMax &&
    !emailErr &&
    linkErrs.every((e) => !e) &&
    !dupKind;

  const pickAvatar = async (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0];
    e.target.value = "";
    if (!f) return;
    const err = imageError(f);
    if (err) return setAvErr(err);
    const url = await readAsURL(f, { square: true });
    if (url && (await imgSize(url))[0] > 0) {
      setAvErr("");
      setAvatar(url);
    } else setAvErr(IMAGE_UNREADABLE);
  };

  const checkHandle = async () => {
    if (handleState.state !== "ok") return;
    try {
      setHandleTaken(!(await teamApi.handleAvailable(handle.toLowerCase())));
    } catch {
      setHandleTaken(false);
    }
  };

  const submit = async () => {
    setTouched(true);
    if (!ok || submitting.current) return;
    submitting.current = true;
    setSaving(true);
    try {
      const imageUrl =
        realAuth && avatar?.startsWith("data:")
          ? await uploadDataUrl(avatar)
          : avatar;
      const profile = {
        name: name.trim(),
        bio,
        avatarUrl: imageUrl,
        links: filled.map(([kind, url]) => ({
          kind,
          url: normalizeLink(url),
        })),
        contactEmail: normalizeContactEmail(contactEmail),
      };
      const saved = team
        ? await teamApi.update(team.id, profile)
        : await teamApi.create({ ...profile, publicId: handle.toLowerCase() });
      wt.toast(team ? "팀 정보를 저장했어요." : "팀을 만들었어요.");
      if (!team) void wt.reloadMyTeams();
      onSaved(saved);
    } catch (e) {
      wt.toast(
        failureText(team ? "팀 정보를 저장하지" : "팀을 만들지", toApiError(e)),
        { err: true },
      );
    } finally {
      submitting.current = false;
      setSaving(false);
    }
  };

  return (
    <div className={formClass}>
      <div className={sectionClass}>
        <h2 className={sectionTitleClass}>팀 프로필</h2>
        <div className="flex items-center gap-4">
          <TeamAvatar
            team={{ name: name || "팀", avatarUrl: avatar }}
            size={72}
          />
          <div className="flex flex-col gap-1.5">
            <div className="flex gap-2">
              <label
                className={cx(
                  buttonClass({ variant: "ghost", size: "sm" }),
                  saving ? "cursor-not-allowed opacity-50" : "cursor-pointer",
                )}
              >
                이미지 변경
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
                  onClick={() => setAvatar(null)}
                >
                  기본 이미지로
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
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={P + "tn"}>
            팀 이름 <span className={requiredMarkClass}>*</span>
            <span className={counterClass}>
              {name.length}/{TEAM_LIMITS.nameMax}
            </span>
          </label>
          <input
            id={P + "tn"}
            className={cx(inputClass, touched && nameErr && "border-wine!")}
            maxLength={TEAM_LIMITS.nameMax}
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
          {touched && nameErr ? (
            <FieldMessage state="err">{nameErr}</FieldMessage>
          ) : (
            <span className={helpClass}>팀 이름은 겹쳐도 괜찮아요.</span>
          )}
        </div>
        {!editing && (
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={P + "th"}>
              공개 아이디 <span className={requiredMarkClass}>*</span>
            </label>
            <input
              id={P + "th"}
              className={cx(
                inputClass,
                "font-mono",
                (handle || touched) &&
                  (handleState.state !== "ok" || handleTaken) &&
                  "border-wine!",
              )}
              value={handle}
              onChange={(e) => {
                setHandle(e.target.value.toLowerCase());
                setHandleTaken(false);
              }}
              onBlur={checkHandle}
              placeholder="예: webter.crew"
            />
            {handleTaken ? (
              <FieldMessage state="err">
                이미 사용 중인 공개 아이디예요.
              </FieldMessage>
            ) : (handle || touched) && handleState.state !== "ok" ? (
              <FieldMessage state="err">{handleState.msg}</FieldMessage>
            ) : (
              <span className={helpClass}>
                팀 주소와 검색에 쓰여요. 회원 아이디와 같은 규칙이고, 회원·팀
                전체에서 하나뿐이에요.
              </span>
            )}
          </div>
        )}
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={P + "tb"}>
            소개 <span className={optionalClass}>선택</span>
            <span className={counterClass}>
              {bio.length}/{TEAM_LIMITS.bioMax}
            </span>
          </label>
          <textarea
            id={P + "tb"}
            className={cx(textareaClass, "min-h-[80px]!")}
            maxLength={TEAM_LIMITS.bioMax}
            value={bio}
            onChange={(e) => setBio(e.target.value)}
          />
        </div>
        <div className={fieldClass}>
          <label className={labelClass} htmlFor={P + "te"}>
            연락 이메일 <span className={optionalClass}>선택</span>
          </label>
          <div
            role="group"
            aria-label="연락 이메일"
            className="grid grid-cols-[1fr_auto_140px] gap-2"
          >
            <input
              id={P + "te"}
              className={cx(inputClass, emailErr && "border-wine!")}
              aria-label="이메일 앞부분"
              aria-invalid={!!emailErr}
              autoComplete="off"
              inputMode="email"
              spellCheck={false}
              value={email.local}
              onChange={(e) => setEmail({ ...email, local: e.target.value })}
            />
            <span className="self-center text-muted" aria-hidden>
              @
            </span>
            <select
              className={selectClass}
              aria-label="이메일 도메인"
              value={email.domain}
              onChange={(e) => setEmail({ ...email, domain: e.target.value })}
            >
              {CONTACT_EMAIL_DOMAINS.map((d) => (
                <option key={d} value={d}>
                  {d}
                </option>
              ))}
              <option value="custom">직접 입력</option>
            </select>
            {email.domain === "custom" && (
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
                value={email.customDomain}
                onChange={(e) =>
                  setEmail({ ...email, customDomain: e.target.value })
                }
              />
            )}
          </div>
          {emailErr ? (
            <FieldMessage state="err">{emailErr}</FieldMessage>
          ) : (
            <span className={helpClass}>
              입력하면 팀 프로필을 보는 누구에게나 공개돼요. 회원 로그인
              이메일과는 별개예요.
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
          {links.length < POLICY.maxProfileLinks && nextKind && (
            <Button
              variant="ghost"
              size="sm"
              className="self-start"
              onClick={() => setLinks([...links, [nextKind, ""]])}
            >
              <Icon name="plus" size={14} />
              링크 추가
            </Button>
          )}
        </div>
      </div>
      <div className={submitBarClass}>
        <Button disabled={saving || (touched && !ok)} onClick={submit}>
          {saving ? "저장 중…" : editing ? "저장" : "팀 만들기"}
        </Button>
      </div>
    </div>
  );
}
