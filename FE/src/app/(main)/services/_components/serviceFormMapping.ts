import type { TeamSummary } from "@/api/teamTypes";
import type { Price, ProjectType, Service, ServiceInput } from "@/api/types";
import { BLANK_PREVIEW, type FormState } from "./serviceFormState";

/**
 * 폼 값을 서버로 보내는 서비스 입력으로 바꾼다. 소유 주체(개인·새 팀·기존 팀)는 등록할 때만 정하고 수정에서는 보내지 않는다.
 * draftRevision 은 임시 저장 정리를 위한 값이다.
 */
export function toServiceInput(
  form: FormState,
  options: { editing: boolean; draftRevision?: string },
): ServiceInput {
  return {
    name: form.name.trim(),
    tagline: form.tagline.trim(),
    url: form.url.trim(),
    cats: form.cats,
    type: form.type as ProjectType,
    devices: form.devices,
    price: form.price as Price,
    desc: form.desc.trim(),
    tags: form.tags,
    github: form.github.trim() || null,
    langs: form.langs.length ? form.langs : ["ko"],
    iconImg: form.iconImg,
    thumbImg: form.thumbImg,
    hasIcon: !!form.iconImg,
    hasThumb: !!form.thumbImg,
    previews: form.pv.length
      ? {
          ratio: form.pvRatio,
          fit: form.pvFit,
          count: form.pv.length,
          imgs: form.pv,
        }
      : null,
    allowGuest: form.allowGuest,
    allowAnon: form.allowAnon,
    allowAnonComment: form.allowAnonComment,
    registrationDraftRevision: options.draftRevision,
    ...(options.editing
      ? {}
      : {
          ownership:
            form.owner !== "team"
              ? ({ type: "PERSONAL" } as const)
              : form.teamChoice === "new"
                ? ({
                    type: "NEW_TEAM",
                    team: {
                      name: form.newTeamName.trim(),
                      publicId: form.newTeamHandle.toLowerCase(),
                      bio: "",
                      avatarUrl: null,
                      links: [],
                      contactEmail: null,
                    },
                  } as const)
                : ({ type: "TEAM", teamId: form.teamChoice } as const),
        }),
  };
}

/**
 * 수정할 때 이미지를 새로 올리지 않았다면 서버에 있던 이미지 표시를 그대로 이어 가는 값.
 * 새로 올렸으면 새 값, 지웠으면 없음, 건드리지 않았으면 원래 값이다.
 */
export function keepExistingAssets(
  form: FormState,
  src: Service,
  data: ServiceInput,
) {
  return {
    hasIcon: form.iconImg ? true : src.iconImg ? false : src.hasIcon,
    hasThumb: form.thumbImg ? true : src.thumbImg ? false : src.hasThumb,
    previews: form.pv.length
      ? data.previews
      : src.previews && !src.previews.imgs
        ? { ...src.previews, ratio: form.pvRatio, fit: form.pvFit }
        : null,
  };
}

/**
 * 등록 화면에서 고른 값을 서버를 거치지 않고 그대로 보여 주는 미리보기용 서비스.
 * 이미지는 브라우저에 있는 파일이고, 팀은 새로 만들 팀이거나 내 팀 중에서 고른 팀이다.
 */
export function buildPreviewService(
  f: FormState,
  src: Service | undefined,
  myTeams: readonly TeamSummary[],
): Service {
  const base = src ?? BLANK_PREVIEW;
  return {
    ...base,
    id: "preview",
    name: f.name || "서비스 이름",
    tagline: f.tagline || "한 줄 소개가 여기에 표시돼요",
    cats: f.cats.length ? f.cats : ["etc"],
    thumbImg: f.thumbImg,
    hasThumb: !!f.thumbImg || (src ? !src.thumbImg && src.hasThumb : false),
    desc: f.desc,
    tags: f.tags,
    type: f.type || base.type,
    devices: f.devices,
    price: f.price || base.price,
    langs: f.langs,
    github: f.github.trim() || null,
    iconImg: f.iconImg,
    hasIcon: !!f.iconImg || (src ? !src.iconImg && src.hasIcon : false),
    previews: f.pv.length
      ? { ratio: f.pvRatio, fit: f.pvFit, count: f.pv.length, imgs: f.pv }
      : null,
    team:
      f.owner !== "team"
        ? null
        : f.teamChoice === "new"
          ? {
              id: "preview-team",
              publicId: f.newTeamHandle || null,
              name: f.newTeamName || "새 팀",
              avatarUrl: null,
              moderated: false,
            }
          : (myTeams.find((t) => t.id === f.teamChoice) ?? null),
    rv: { up: 0, down: 0, none: 0 },
    sc: [0, 0, 0, 0],
  };
}
