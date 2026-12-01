/** 문자열을 클립보드에 복사한다. 실패하면 오류를 던진다. */
export async function copyText(text: string) {
  if (navigator.clipboard && window.isSecureContext) {
    await navigator.clipboard.writeText(text);
    return;
  }
  // Clipboard API가 없는 환경에서는 기존 링크 복사와 같은 방식으로 처리한다.
  const previous = document.activeElement as HTMLElement | null;
  const field = document.createElement("textarea");
  field.value = text;
  field.readOnly = true;
  field.style.position = "fixed";
  field.style.left = "-9999px";
  try {
    document.body.appendChild(field);
    field.select();
    if (!document.execCommand("copy")) throw new Error("Copy failed");
  } finally {
    field.remove();
    previous?.focus({ preventScroll: true });
  }
}
