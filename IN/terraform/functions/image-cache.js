// 기존 공개 이미지에도 브라우저 캐시를 제공한다. 오류·비공개 경로·원본의 명시적 정책은 유지한다.
function handler(event) {
  var response = event.response;
  var headers = response.headers;
  if (
    response.statusCode === 200 &&
    event.request.uri.indexOf('/uploads/') === 0 &&
    !headers['cache-control'] &&
    headers['content-type'] &&
    headers['content-type'].value.indexOf('image/') === 0
  ) {
    headers['cache-control'] = { value: 'public, max-age=86400' };
  }
  return response;
}
