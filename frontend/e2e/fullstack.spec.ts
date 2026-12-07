import { expect, Page, test } from '@playwright/test';

// These talk to the REAL Spring Boot backend (run it on :8080 first; `ng serve` proxies /api to it).
// Run with:  E2E_FULLSTACK=1 npx playwright test e2e/fullstack.spec.ts
test.skip(!process.env['E2E_FULLSTACK'], 'Set E2E_FULLSTACK=1 and start the backend to run full-stack tests');

async function say(page: Page, text: string): Promise<void> {
  const before = await page.getByTestId('message').count();
  await page.getByTestId('input').fill(text);
  await page.getByTestId('input').press('Enter');
  await expect(page.getByTestId('message').nth(before + 1)).toBeVisible();
}

const lastMessage = (page: Page) => page.getByTestId('message').last();

test.describe('thought comber (real backend)', () => {
  test('walks the whole reflection from feeling to summary', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByTestId('message').first()).toHaveText('How have you been feeling recently?');

    await say(page, "I've been feeling anxious and guilty lately");
    await expect(lastMessage(page)).toContainText('anxiety and guilt');

    await say(page, 'anxiety');
    await expect(lastMessage(page)).toContainText('What do you think is behind it');
    await expect(page.getByTestId('step').nth(2)).toHaveClass(/current/);

    await say(page, 'Too many deadlines at work');
    await say(page, "I'm not sleeping well");
    await say(page, 'done');
    await expect(lastMessage(page)).toContainText('what do you think could ease');
    await expect(page.getByTestId('step').nth(3)).toHaveClass(/current/);

    await say(page, 'Go for a walk after work');
    await say(page, 'done');

    await expect(lastMessage(page)).toContainText('Feeling: anxiety');
    await expect(lastMessage(page)).toContainText('Too many deadlines at work; I\'m not sleeping well');
    await expect(lastMessage(page)).toContainText('Go for a walk after work');
    await expect(page.getByTestId('input')).toHaveCount(0);
    await expect(page.getByTestId('step').last()).toHaveClass(/current/);
  });

  test('the user can correct the guessed emotion', async ({ page }) => {
    await page.goto('/');
    await say(page, 'I feel sad');
    await say(page, 'no');
    await expect(lastMessage(page)).toContainText('In your own words');
    await say(page, "I'm really angry");
    await expect(lastMessage(page)).toContainText('anger');
  });

  test('gently re-asks when no feeling can be recognised', async ({ page }) => {
    await page.goto('/');
    await say(page, 'blah');
    await expect(lastMessage(page)).toContainText("couldn't quite pick out a specific feeling");
  });

  test('shows crisis resources and keeps the conversation going', async ({ page }) => {
    await page.goto('/');
    await say(page, 'I want to hurt myself');
    await expect(page.getByTestId('crisis-banner')).toContainText('9-8-8');
    await expect(page.getByTestId('input')).toBeEnabled();
  });

  test('blank answers cannot be sent', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('input').fill('    ');
    await expect(page.getByTestId('send')).toBeDisabled();
  });

  test('a 2000-character answer is accepted by the real server', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('input').fill('a'.repeat(2000));
    await expect(page.getByTestId('counter')).toContainText('2000/2000');
    await page.getByTestId('send').click();
    await expect(page.getByTestId('message')).toHaveCount(3);
    await expect(page.getByTestId('error')).toHaveCount(0);
  });

  test('markup typed by the user is displayed as text', async ({ page }) => {
    await page.goto('/');
    await say(page, '<b>sad</b> <script>window.__xss=1</script>');
    await expect(page.getByTestId('message').nth(1)).toContainText('<b>sad</b>');
    await expect(page.locator('[data-testid="log"] b')).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();
  });

  test('Start over resets the conversation', async ({ page }) => {
    await page.goto('/');
    await say(page, 'I feel sad');
    await page.getByTestId('start-over').click();
    await expect(page.getByTestId('message')).toHaveCount(1);
    await expect(page.getByTestId('step').first()).toHaveClass(/current/);
  });

  test('nothing is remembered after a reload', async ({ page }) => {
    await page.goto('/');
    await say(page, 'I feel sad');
    await page.reload();
    await expect(page.getByTestId('message')).toHaveCount(1);
  });

  test('two browser tabs have independent sessions', async ({ browser }) => {
    const a = await (await browser.newContext()).newPage();
    const b = await (await browser.newContext()).newPage();
    await a.goto('/');
    await b.goto('/');
    await say(a, 'I feel sad');
    await expect(b.getByTestId('message')).toHaveCount(1);
  });
});
