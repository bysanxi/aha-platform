import { afterEach, expect, it, vi } from 'vitest';

import { request } from './http';

afterEach(() => {
  vi.unstubAllGlobals();
});

it('preserves MySQL bigint IDs and keeps normal integers numeric', async () => {
  vi.stubGlobal(
    'fetch',
    async () =>
      new Response('{"code":200,"data":{"id":2011807735754166274,"total":10}}'),
  );
  expect(await request('/users/page', 'test')).toEqual({
    id: '2011807735754166274',
    total: 10,
  });
});

it('rejects business failures even when HTTP succeeds', async () => {
  vi.stubGlobal(
    'fetch',
    async () => new Response('{"code":400,"message":"请求无效"}'),
  );
  await expect(request('/users/page', 'test')).rejects.toMatchObject({
    code: 400,
    message: '请求无效',
  });
});

it('keeps a 403 even if a proxy returned a non-JSON error', async () => {
  vi.stubGlobal('fetch', async () => new Response('denied', { status: 403 }));
  await expect(request('/users/page', 'test')).rejects.toMatchObject({
    code: 403,
  });
});
