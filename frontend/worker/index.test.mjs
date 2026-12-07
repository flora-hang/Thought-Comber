import assert from 'node:assert/strict';
import test from 'node:test';
import worker from './index.mjs';

const env = {
  BACKEND_URL: 'https://api.example.com',
  ASSETS: { fetch: async (req) => new Response('asset:' + new URL(req.url).pathname) },
};

async function withFetchStub(stub, run) {
  const real = globalThis.fetch;
  globalThis.fetch = stub;
  try {
    await run();
  } finally {
    globalThis.fetch = real;
  }
}

test('forwards /api requests to the back end, keeping path, query, method and body', async () => {
  let seen;
  await withFetchStub(
    async (url, init) => {
      seen = { url, init };
      return new Response('{"ok":true}', { status: 201 });
    },
    async () => {
      const request = new Request('https://thought.example.com/api/sessions/abc/answers?x=1', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ text: 'sad' }),
      });
      const res = await worker.fetch(request, env);
      assert.equal(res.status, 201);
      assert.equal(seen.url, 'https://api.example.com/api/sessions/abc/answers?x=1');
      assert.equal(seen.init.method, 'POST');
      assert.equal(new TextDecoder().decode(seen.init.body), '{"text":"sad"}');
      assert.equal(seen.init.headers.get('content-type'), 'application/json');
    },
  );
});

test('GET requests are forwarded without a body', async () => {
  let seen;
  await withFetchStub(
    async (url, init) => {
      seen = init;
      return new Response('{}');
    },
    async () => {
      await worker.fetch(new Request('https://thought.example.com/api/sessions/abc'), env);
      assert.equal(seen.method, 'GET');
      assert.equal(seen.body, undefined);
    },
  );
});

test('passes back end error statuses through unchanged', async () => {
  await withFetchStub(
    async () => new Response('{"code":"SESSION_NOT_FOUND"}', { status: 404 }),
    async () => {
      const res = await worker.fetch(new Request('https://thought.example.com/api/sessions/x'), env);
      assert.equal(res.status, 404);
    },
  );
});

test('serves everything else from the static files', async () => {
  let called = false;
  await withFetchStub(
    async () => {
      called = true;
      return new Response('should not be called');
    },
    async () => {
      const res = await worker.fetch(new Request('https://thought.example.com/index.html'), env);
      assert.equal(await res.text(), 'asset:/index.html');
      assert.equal(called, false);
    },
  );
});

test('does not forward look-alike paths such as /apix or /api', async () => {
  for (const path of ['/apix/sessions', '/api', '/my/api/sessions']) {
    const res = await worker.fetch(new Request('https://thought.example.com' + path), env);
    assert.equal(await res.text(), 'asset:' + path);
  }
});

test('reports a clear error when the back end address is missing', async () => {
  const res = await worker.fetch(new Request('https://thought.example.com/api/sessions'), { ASSETS: env.ASSETS });
  assert.equal(res.status, 500);
});
