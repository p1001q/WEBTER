"use client";

import { useEffect, useId, useRef, useState, type ChangeEvent } from "react";
import { aiApi, type AutofillResult } from "@/api/real/aiApi";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { ProgressButton } from "@/components/ui/ProgressButton";
import { useFakeProgress } from "@/lib/useFakeProgress";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  textareaClass,
} from "@/components/ui/field";
import { cx } from "@/lib/cx";
import { githubCheck } from "@/domain/validation";
import { AutofillResultView } from "./AutofillResultView";
import {
  DESC_INPUT_MAX,
  MD_FILE_MAX_CHARS,
  checkMarkdownFile,
  materialLine,
  planApply,
} from "./autofillView";
import type { FormState } from "./serviceFormState";

type Source = "text" | "md" | "github";

const saveKey = (url: string) => `webter:autofill:${url}`;

/** 같은 주소의 마지막 분석 결과를 이 브라우저에 기억해 둔다(닫았다 열어도 다시 분석하지 않고 재반영할 수 있다) */
function loadSaved(
  url: string,
): { result: AutofillResult; images: string[] } | null {
  try {
    const raw = localStorage.getItem(saveKey(url));
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function save(url: string, result: AutofillResult, images: string[]) {
  try {
    const size = images.reduce((n, i) => n + i.length, 0);
    localStorage.setItem(
      saveKey(url),
      JSON.stringify({ result, images: size < 1_500_000 ? images : [] }),
    );
  } catch {
    // 저장 공간이 없으면 기억하지 않는다
  }
}

const HELP = [
  "공개되지 않았거나 로그인해야 볼 수 있는 페이지는 읽을 수 없어요",
  "화면이 자바스크립트로만 그려지면 글을 읽지 못할 수 있어요",
  "접속을 막거나 느린 사이트는 가져오지 못할 수 있어요",
  "소개 글이 짧거나 없으면 확실한 내용만 채우고 비워 둬요",
  "가격·유형·버전은 주소만으로 알 수 없어 직접 입력해야 해요",
];

/**
 * AI 자동 채우기 모달(A-1). 서비스 주소(필수)와 선택 자료(설명·MD 파일·공개 GitHub)로 초안을 만들고,
 * 빈 항목만 기존 등록 양식에 반영한다. 분석이 실패해도 수동 등록은 그대로 할 수 있다.
 */
export function AutofillModal({
  url,
  serviceId,
  form,
  remaining,
  onClose,
  onUsed,
  onApply,
}: {
  url: string;
  serviceId?: string;
  /** 현재 양식 값(이미 쓴 값은 유지하기 위해 읽는다) */
  form: FormState;
  remaining?: number;
  onClose: () => void;
  onUsed: () => void;
  onApply: (patch: Partial<FormState>) => void;
}) {
  const hid = useId();
  // 도움말은 열린 뒤 3초가 지나면 저절로 닫힌다
  const [tip, setTip] = useState(false);
  const tipTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const showTip = () => {
    setTip(true);
    if (tipTimer.current) clearTimeout(tipTimer.current);
    tipTimer.current = setTimeout(() => setTip(false), 3000);
  };
  useEffect(
    () => () => {
      if (tipTimer.current) clearTimeout(tipTimer.current);
    },
    [],
  );
  const [source, setSource] = useState<Source>("text");
  const [description, setDescription] = useState("");
  const [markdown, setMarkdown] = useState("");
  const [fileName, setFileName] = useState("");
  const [fileError, setFileError] = useState("");
  const [github, setGithub] = useState("");
  const [saved] = useState(() => loadSaved(url));
  const [state, setState] = useState<
    | { kind: "input" }
    | { kind: "running" }
    | { kind: "error"; message: string }
    | { kind: "result"; result: AutofillResult }
  >(
    saved
      ? { kind: "result", result: { ...saved.result, cached: true } }
      : { kind: "input" },
  );
  const [images, setImages] = useState<string[]>(saved?.images ?? []);
  // 반영하지 않기로 한 항목(기본은 모두 반영)
  const [off, setOff] = useState<ReadonlySet<string>>(new Set());
  const [imagesLoading, setImagesLoading] = useState(false);
  const [picked, setPicked] = useState<number | null>(null);
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);
  const busy = useRef(false);
  const ghErr = githubCheck(github);
  const thumbEmpty = !form.thumbImg;

  const onFile = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    const problem = checkMarkdownFile(file);
    if (problem) return setFileError(problem);
    const text = await file.text();
    if (text.length > MD_FILE_MAX_CHARS)
      return setFileError(
        `내용이 너무 길어요. ${MD_FILE_MAX_CHARS.toLocaleString("ko-KR")}자 이하만 쓸 수 있어요.`,
      );
    setFileError("");
    setMarkdown(text);
    setFileName(file.name);
  };

  const run = async (force: boolean) => {
    if (busy.current || ghErr) return;
    busy.current = true;
    setState({ kind: "running" });
    setImages([]);
    setPicked(null);
    try {
      const result = await aiApi.autofill({
        url,
        description,
        markdown,
        githubUrl: github.trim(),
        force,
        serviceId,
      });
      if (!alive.current) return;
      setState({ kind: "result", result });
      setOff(new Set());
      save(url, result, []);
      // OG 이미지 후보는 서버가 안전하게 가져온 data 주소로 받아 미리 보여 준다(가져오지 못한 후보는 뺀다)
      if (thumbEmpty && result.images.length) {
        setImagesLoading(true);
        const loaded = await Promise.all(
          result.images.map((i) =>
            aiApi.importImage(i.url, serviceId).then(
              (r) => r.dataUrl,
              () => null,
            ),
          ),
        );
        if (alive.current) {
          const ok = loaded.filter((d): d is string => !!d);
          setImages(ok);
          setImagesLoading(false);
          save(url, result, ok);
        }
      }
    } catch (e) {
      const err = toApiError(e);
      if (alive.current)
        setState({
          kind: "error",
          message:
            err.kind === "rule"
              ? err.message
              : failureText("AI 분석을 하지", err),
        });
    } finally {
      busy.current = false;
      onUsed();
    }
  };

  const running = state.kind === "running";
  const pct = useFakeProgress(running, 25_000);
  const result = state.kind === "result" ? state.result : null;
  const plan = result ? planApply(form, result, true) : null;
  return (
    <Modal onClose={onClose} labelledBy={hid} width={680} locked={running}>
      <h3 id={hid} className="flex items-center gap-2">
        AI 자동 채우기
        <span className="relative inline-grid">
          <button
            type="button"
            aria-label="서비스 링크만으로 자동 채우기가 잘 안 되는 이유"
            aria-expanded={tip}
            className="grid size-5 cursor-help place-items-center rounded-full border border-border-strong bg-transparent p-0 text-muted"
            onMouseEnter={showTip}
            onFocus={showTip}
            onClick={showTip}
          >
            <Icon name="help" size={12} />
          </button>
          <span
            role="tooltip"
            className={cx(
              "pointer-events-none absolute top-full left-0 z-10 mt-2 w-[380px] max-w-[80vw] [text-wrap:pretty] [word-break:keep-all] rounded-md border border-border bg-card p-3 text-left text-12 leading-[1.6] font-normal text-text-2 shadow-pop transition-opacity",
              tip ? "visible opacity-100" : "invisible opacity-0",
            )}
          >
            <b className="mb-1 block text-12 text-ink">
              링크만으로 잘 안 채워지는 이유
            </b>
            {HELP.map((h) => (
              <span key={h} className="block">
                - {h}
              </span>
            ))}
          </span>
        </span>
      </h3>
      {result && plan ? (
        <AutofillResultView
          result={result}
          plan={plan}
          images={images}
          imagesLoading={imagesLoading}
          thumbEmpty={thumbEmpty}
          pickedImage={picked}
          onPickImage={setPicked}
          onRetryForce={() => run(true)}
          onBack={() => setState({ kind: "input" })}
          off={off}
          form={form}
          onToggle={(key, on) =>
            setOff((prev) => {
              const next = new Set(prev);
              if (on) next.delete(key);
              else next.add(key);
              return next;
            })
          }
          onApply={() => {
            const patch = { ...plan.patch } as Record<string, unknown>;
            for (const key of off) delete patch[key];
            onApply({
              ...(patch as Partial<FormState>),
              ...(picked != null && images[picked]
                ? { thumbImg: images[picked] }
                : {}),
            });
            onClose();
          }}
        />
      ) : (
        <div className="grid gap-4">
          <p className="m-0">
            서비스 주소와 아래 자료에서 확인되는 정보만으로 서비스
            이름·소개·상세 설명·용도·태그·대표 이미지 후보를 만들어 줘요.
            확실하지 않은 항목은 비워 두고, 이미 입력한 항목은 바꾸지 않아요.
          </p>
          <Note>
            <Icon name="info" size={16} />
            분석을 시작하면 서비스 주소의 공개 페이지, 공개 GitHub README,
            아래에 입력한 글이 외부 AI 서비스(Google Gemini)로 전송돼요.
            개인정보·비밀번호·API 키는 넣지 마세요. 입력한 글은 WEBTER 서버에
            저장하지 않아요.
          </Note>
          <div className={fieldClass}>
            <span className={labelClass}>서비스 주소</span>
            <p className="m-0 rounded-md bg-field px-3.5 py-2.5 font-mono text-13 break-all">
              {url}
            </p>
          </div>
          <div className={fieldClass}>
            <span className={labelClass}>
              추가 자료{" "}
              <span className="text-12 font-medium text-muted">선택</span>
            </span>
            <SegmentedControl
              label="추가 자료 종류"
              value={source}
              onChange={setSource}
              options={[
                ["text", "설명 텍스트"],
                ["md", "MD 파일"],
                ["github", "공개 GitHub"],
              ]}
            />
            {source === "text" && (
              <>
                <label className={labelClass} htmlFor={hid + "-desc"}>
                  서비스 설명
                  <span className={counterClass}>
                    {description.length}/{DESC_INPUT_MAX}
                  </span>
                </label>
                <textarea
                  id={hid + "-desc"}
                  className={textareaClass}
                  maxLength={DESC_INPUT_MAX}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="서비스를 소개하는 글을 붙여 넣어 주세요"
                />
              </>
            )}
            {source === "md" && (
              <>
                <div className="flex flex-wrap items-center gap-2">
                  <label className="inline-flex h-ctl-sm cursor-pointer items-center gap-1.5 rounded-pill border border-border bg-card px-3 text-13 font-semibold hover:bg-light">
                    <Icon name="upload" size={14} />
                    파일 선택
                    <input
                      type="file"
                      accept=".md,.markdown,.txt,text/markdown,text/plain"
                      className="sr-only"
                      onChange={onFile}
                    />
                  </label>
                  {fileName && (
                    <>
                      <span className="text-13 break-all">{fileName}</span>
                      <button
                        type="button"
                        className="text-13 text-muted underline"
                        onClick={() => {
                          setMarkdown("");
                          setFileName("");
                        }}
                      >
                        지우기
                      </button>
                    </>
                  )}
                </div>
                <p className={helpClass}>
                  .md·.txt 파일, 3만 자 이하. 파일 내용은 브라우저에서 글로 읽어
                  분석에만 쓰고 파일 자체는 올리지 않아요.
                </p>
                {fileError && (
                  <FieldMessage state="err">{fileError}</FieldMessage>
                )}
              </>
            )}
            {source === "github" && (
              <>
                <label className={labelClass} htmlFor={hid + "-gh"}>
                  공개 GitHub 저장소 주소
                </label>
                <input
                  id={hid + "-gh"}
                  className={inputClass}
                  value={github}
                  onChange={(e) => setGithub(e.target.value)}
                  placeholder="https://github.com/아이디/저장소"
                  inputMode="url"
                />
                <p className={helpClass}>
                  README 같은 공개 문서만 읽어요. 저장소의 코드는 실행하지 않고
                  비공개 저장소는 읽을 수 없어요.
                </p>
                {ghErr && <FieldMessage state="err">{ghErr}</FieldMessage>}
              </>
            )}
            <p className={helpClass}>
              분석에 쓸 자료: {materialLine({ description, markdown, github })}
            </p>
          </div>
          {state.kind === "error" && (
            <div className="grid gap-1">
              <FieldMessage state="err">{state.message}</FieldMessage>
              <p className="m-0 text-13 text-muted">
                AI 분석이 안 돼도 서비스 정보는 직접 입력해서 등록할 수 있어요.
              </p>
            </div>
          )}
          {running && (
            <Note role="status">
              <Icon name="info" size={16} />
              분석 중이에요. 보통 10~30초 걸려요. 창을 닫지 말아 주세요.
            </Note>
          )}
          <div className="flex flex-wrap items-center justify-end gap-3">
            {remaining !== undefined && (
              <span className="mr-auto text-13 text-muted">
                오늘 {remaining}회 남음 · 같은 자료의 24시간 이내 결과는 횟수를
                쓰지 않아요
              </span>
            )}
            <Button variant="ghost" onClick={onClose} disabled={running}>
              닫기
            </Button>
            <ProgressButton
              busy={running}
              pct={pct}
              idle="분석하기"
              running="분석 중"
              disabled={!!ghErr}
              onClick={() => run(false)}
            />
          </div>
        </div>
      )}
    </Modal>
  );
}
