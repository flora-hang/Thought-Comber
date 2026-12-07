import { expect, Page, test } from '@playwright/test';

// These tests run the real Angular app in a real browser against a scripted fake API,
// so they need no backend. See fullstack.spec.ts for tests against the real Spring Boot server.

const FIRST = 'How have you been feeling recently?';

type Json = Record<string, unknown>;

function view(over: Json = {}): Json {
  return {
    id: 's1',
    stage: 'FEELING',
    prompt: FIRST,
    messages: [{ role: 'assistant', text: FIRST }],
    candidateEmotions: [],
    causes: [],
    solutions: [],
    crisis: false,
    complete: false,
    disclaimer: 'This is a self-reflection tool, not therapy or medical advice.',
    ...over,
  };
}

interface Reply {
  status?: number;
  body: Json;
}

async function mockApi(page: Page, replies: Reply[]): Promise<{ sent: string[] }> {
  const seen = { sent: [] as string[] };
  let i = 0;
  await page.route('**/api/sessions', (route) => route.fulfill({ status: 201, json: view() }));
  await page.route('**/api/sessions/*', (route) =>
    route.request().method() === 'DELETE'
      ? route.fulfill({ status: 204 })
      : route.fulfill({ status: 200, json: view() }),
  );
  await page.route('**/api/sessions/*/answers', (route) => {
    seen.sent.push(route.request().postDataJSON().text);
    const reply = replies[Math.min(i++, replies.length - 1)];
    return route.fulfill({ status: reply.status ?? 200, json: reply.body });
  });
  return seen;
}

test.describe('thought comber (mocked API)', () => {
  test('opens with the first question and the disclaimer', async ({ page }) => {
    await mockApi(page, [{ body: view() }]);
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Thought Comber' })).toBeVisible();
    await expect(page.getByTestId('message')).toHaveText([FIRST]);
    await expect(page.getByTestId('disclaimer')).toContainText('not therapy');
    await expect(page.getByTestId('step').first()).toHaveClass(/current/);
  });

  test('Send is disabled until there is something to send', async ({ page }) => {
    await mockApi(page, [{ body: view() }]);
    await page.goto('/');
    const send = page.getByTestId('send');
    await expect(send).toBeDisabled();
    await page.getByTestId('input').fill('   ');
    await expect(send).toBeDisabled();
    await page.getByTestId('input').fill('sad');
    await expect(send).toBeEnabled();
  });

  test('sending with Enter shows the reply and moves the progress bar', async ({ page }) => {
    const seen = await mockApi(page, [
      {
        body: view({
          stage: 'CLARIFY_EMOTION',
          messages: [
            { role: 'assistant', text: FIRST },
            { role: 'user', text: 'I feel sad' },
            { role: 'assistant', text: 'It sounds like you may be feeling sadness. Does that fit?' },
          ],
        }),
      },
    ]);
    await page.goto('/');
    await page.getByTestId('input').fill('I feel sad');
    await page.getByTestId('input').press('Enter');
    await expect(page.getByTestId('message')).toHaveCount(3);
    await expect(page.getByTestId('message').nth(2)).toContainText('sadness');
    await expect(page.getByTestId('step').nth(1)).toHaveClass(/current/);
    await expect(page.getByTestId('input')).toHaveValue('');
    expect(seen.sent).toEqual(['I feel sad']);
  });

  test('Shift+Enter makes a new line instead of sending', async ({ page }) => {
    const seen = await mockApi(page, [{ body: view() }]);
    await page.goto('/');
    const input = page.getByTestId('input');
    await input.fill('line one');
    await input.press('Shift+Enter');
    await input.pressSequentially('line two');
    await expect(input).toHaveValue('line one\nline two');
    expect(seen.sent).toEqual([]);
  });

  test('works with the keyboard alone', async ({ page }) => {
    const seen = await mockApi(page, [{ body: view() }]);
    await page.goto('/');
    await page.getByTestId('input').focus();
    await page.keyboard.type('anxious');
    await page.keyboard.press('Tab');
    await expect(page.getByTestId('send')).toBeFocused();
    await page.keyboard.press('Enter');
    await expect.poll(() => seen.sent).toEqual(['anxious']);
  });

  test('a failed send keeps the draft and shows a clear message', async ({ page }) => {
    await mockApi(page, [{ status: 500, body: {} }]);
    await page.goto('/');
    await page.getByTestId('input').fill('my long careful thought');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('error')).toContainText('Something went wrong');
    await expect(page.getByTestId('input')).toHaveValue('my long careful thought');
  });

  test('shows the server validation message', async ({ page }) => {
    await mockApi(page, [{ status: 400, body: { code: 'INVALID_ANSWER', message: 'That answer is too long.' } }]);
    await page.goto('/');
    await page.getByTestId('input').fill('x');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('error')).toContainText('too long');
  });

  test('shows the crisis banner prominently when the reply flags it', async ({ page }) => {
    await mockApi(page, [{ body: view({ crisis: true, crisisMessage: 'Please call or text 9-8-8 (Canada) or 911.' }) }]);
    await page.goto('/');
    await expect(page.getByTestId('crisis-banner')).toHaveCount(0);
    await page.getByTestId('input').fill('I want to die');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('crisis-banner')).toContainText('9-8-8');
    await expect(page.getByRole('alert').first()).toBeVisible();
  });

  test('hides the answer box when the session is complete', async ({ page }) => {
    await mockApi(page, [
      {
        body: view({
          stage: 'COMPLETE',
          complete: true,
          summary: 'Here is what you worked through.',
          messages: [{ role: 'assistant', text: 'Here is what you worked through.\nFeeling: sadness' }],
        }),
      },
    ]);
    await page.goto('/');
    await page.getByTestId('input').fill('done');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('input')).toHaveCount(0);
    await expect(page.getByTestId('message').first()).toContainText('Feeling: sadness');
    await expect(page.getByTestId('step').last()).toHaveClass(/current/);
  });

  test('user text is shown as text, never run as HTML', async ({ page }) => {
    const evil = '<img src=x onerror="window.__xss=1">';
    await mockApi(page, [
      { body: view({ messages: [{ role: 'assistant', text: FIRST }, { role: 'user', text: evil }] }) },
    ]);
    await page.goto('/');
    await page.getByTestId('input').fill(evil);
    await page.getByTestId('send').click();
    await expect(page.getByTestId('message').nth(1)).toHaveText(evil);
    await expect(page.locator('[data-testid="log"] img')).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();
  });

  test('Start over asks for a fresh session', async ({ page }) => {
    await mockApi(page, [{ body: view({ stage: 'CAUSES' }) }]);
    await page.goto('/');
    await page.getByTestId('input').fill('sad');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('step').nth(2)).toHaveClass(/current/);
    const deleted = page.waitForRequest((r) => r.method() === 'DELETE');
    await page.getByTestId('start-over').click();
    await deleted;
    await expect(page.getByTestId('step').first()).toHaveClass(/current/);
    await expect(page.getByTestId('message')).toHaveCount(1);
  });

  test('shows a retry button when the app cannot start a session', async ({ page }) => {
    let calls = 0;
    await page.route('**/api/sessions', (route) => {
      calls++;
      return calls === 1 ? route.fulfill({ status: 500, json: {} }) : route.fulfill({ status: 201, json: view() });
    });
    await page.goto('/');
    await expect(page.getByTestId('error')).toContainText("Couldn't start");
    await page.getByTestId('retry').click();
    await expect(page.getByTestId('message')).toHaveCount(1);
  });

  test('is usable on a phone-sized screen', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 640 });
    await mockApi(page, [{ body: view() }]);
    await page.goto('/');
    await expect(page.getByTestId('send')).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
    expect(overflow).toBe(false);
  });
});
