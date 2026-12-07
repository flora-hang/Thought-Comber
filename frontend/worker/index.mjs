// Cloudflare Worker: serves the Angular files and forwards /api/* calls to the Spring Boot back end.
// Because the browser only ever talks to one address, no CORS setup is needed.

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (!url.pathname.startsWith('/api/')) {
      return env.ASSETS.fetch(request);
    }
    if (!env.BACKEND_URL) {
      return new Response('Back end is not configured.', { status: 500 });
    }

    const target = new URL(url.pathname + url.search, env.BACKEND_URL);
    const hasBody = request.method !== 'GET' && request.method !== 'HEAD';
    return fetch(target.toString(), {
      method: request.method,
      headers: request.headers,
      body: hasBody ? await request.arrayBuffer() : undefined,
      redirect: 'manual',
    });
  },
};
