const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { runInNewContext } = require('node:vm');
const { test } = require('node:test');
const handler = runInNewContext(readFileSync(join(__dirname, '../functions/image-cache.js'), 'utf8') + '\nhandler');
const event = (statusCode = 200, uri = '/uploads/demo/a.jpg', headers = {}) => ({ request: { uri }, response: { statusCode, headers: { 'content-type': { value: 'image/jpeg' }, ...headers } } });
test('기존 공개 이미지 성공 응답에만 하루 캐시 기본값을 제공한다', () => {
  assert.equal(handler(event()).headers['cache-control'].value, 'public, max-age=86400');
  for (const e of [event(404), event(403), event(500), event(200, '/private/inquiries/a.jpg'), event(200, '/uploads/a', { 'content-type': { value: 'text/html' } })])
    assert.equal(handler(e).headers['cache-control'], undefined);
});
test('원본이 명시한 캐시 제한은 덮어쓰지 않는다', () => {
  for (const value of ['private, no-store', 'no-cache', 'public, max-age=300'])
    assert.equal(handler(event(200, '/uploads/a', { 'cache-control': { value } })).headers['cache-control'].value, value);
});
