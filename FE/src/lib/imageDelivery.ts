/** 공개 업로드 전용 CloudFront. 임의 외부 주소·비공개 문의 첨부는 이미지 프록시에 보내지 않는다. */
export const IMAGE_HOST = "d3ajke6npyg3fa.cloudfront.net";

export function optimizableImage(src: string): boolean {
  try {
    const url = new URL(src);
    return (
      url.protocol === "https:" &&
      url.hostname === IMAGE_HOST &&
      !url.port &&
      !url.username &&
      !url.password &&
      !url.search &&
      !url.hash &&
      url.pathname.startsWith("/uploads/")
    );
  } catch {
    return false;
  }
}
