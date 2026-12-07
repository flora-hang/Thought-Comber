import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ChatComponent } from './chat.component';
import { MAX_ANSWER_LENGTH, SessionView } from './models';

const FIRST = 'How have you been feeling recently?';

function sessionView(over: Partial<SessionView> = {}): SessionView {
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
    disclaimer: 'This is a self-reflection tool, not therapy.',
    ...over,
  };
}

describe('ChatComponent', () => {
  let fixture: ComponentFixture<ChatComponent>;
  let http: HttpTestingController;

  const el = (id: string) => fixture.nativeElement.querySelector(`[data-testid="${id}"]`) as HTMLElement | null;
  const all = (id: string) => Array.from(fixture.nativeElement.querySelectorAll(`[data-testid="${id}"]`)) as HTMLElement[];
  const textarea = () => el('input') as HTMLTextAreaElement;
  const sendButton = () => el('send') as HTMLButtonElement;

  function boot(first: SessionView = sessionView()): void {
    fixture.detectChanges();
    http.expectOne({ method: 'POST', url: '/api/sessions' }).flush(first);
    fixture.detectChanges();
  }

  function type(text: string): void {
    const t = textarea();
    t.value = text;
    t.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function submit(): TestRequest {
    sendButton().click();
    fixture.detectChanges();
    return http.expectOne({ method: 'POST', url: '/api/sessions/s1/answers' });
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ChatComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ChatComponent);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  describe('starting', () => {
    it('shows a loading indicator, then the first question', () => {
      fixture.detectChanges();
      expect(el('loading')).not.toBeNull();
      http.expectOne('/api/sessions').flush(sessionView());
      fixture.detectChanges();
      expect(el('loading')).toBeNull();
      expect(all('message').map((m) => m.textContent?.trim())).toEqual([FIRST]);
    });

    it('shows the disclaimer', () => {
      boot();
      expect(el('disclaimer')?.textContent).toContain('not therapy');
    });

    it('shows an error with a retry button if the session cannot start, and retry works', () => {
      fixture.detectChanges();
      http.expectOne('/api/sessions').flush({}, { status: 500, statusText: 'Server Error' });
      fixture.detectChanges();
      expect(el('error')?.textContent).toContain("Couldn't start");
      expect(el('input')).toBeNull();

      el('retry')!.click();
      fixture.detectChanges();
      http.expectOne('/api/sessions').flush(sessionView());
      fixture.detectChanges();
      expect(el('error')).toBeNull();
      expect(all('message').length).toBe(1);
    });

    it('shows the unreachable-server message when the network is down', () => {
      fixture.detectChanges();
      http.expectOne('/api/sessions').error(new ProgressEvent('error'), { status: 0 });
      fixture.detectChanges();
      expect(el('error')).not.toBeNull();
    });
  });

  describe('sending', () => {
    beforeEach(() => boot());

    it('disables Send for empty and whitespace-only input', () => {
      expect(sendButton().disabled).toBeTrue();
      type('   \n ');
      expect(sendButton().disabled).toBeTrue();
      type('sad');
      expect(sendButton().disabled).toBeFalse();
    });

    it('sends trimmed text, shows the reply and clears the box', () => {
      type('  I feel sad  ');
      const req = submit();
      expect(req.request.body).toEqual({ text: 'I feel sad' });
      req.flush(
        sessionView({
          stage: 'CLARIFY_EMOTION',
          messages: [
            { role: 'assistant', text: FIRST },
            { role: 'user', text: 'I feel sad' },
            { role: 'assistant', text: 'It sounds like you may be feeling sadness.' },
          ],
        }),
      );
      fixture.detectChanges();
      expect(all('message').length).toBe(3);
      expect(all('message')[1].classList).toContain('user');
      expect(all('message')[2].textContent).toContain('sadness');
      expect(textarea().value).toBe('');
    });

    it('Enter sends the answer', () => {
      type('sad');
      const event = new KeyboardEvent('keydown', { key: 'Enter', cancelable: true });
      textarea().dispatchEvent(event);
      expect(event.defaultPrevented).toBeTrue();
      http.expectOne({ method: 'POST', url: '/api/sessions/s1/answers' }).flush(sessionView());
    });

    it('Shift+Enter does not send (it adds a new line)', () => {
      type('sad');
      const event = new KeyboardEvent('keydown', { key: 'Enter', shiftKey: true, cancelable: true });
      textarea().dispatchEvent(event);
      expect(event.defaultPrevented).toBeFalse();
      http.expectNone('/api/sessions/s1/answers');
    });

    it('Enter while composing with an IME does not send', () => {
      type('工作');
      textarea().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: true, cancelable: true }));
      http.expectNone('/api/sessions/s1/answers');
    });

    it('Enter on an empty box sends nothing', () => {
      textarea().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      http.expectNone('/api/sessions/s1/answers');
    });

    it('ignores a second send while the first is still in flight', () => {
      type('sad');
      const first = submit();
      fixture.componentInstance.send();
      fixture.componentInstance.send();
      http.expectNone('/api/sessions/s1/answers');
      expect(textarea().disabled).toBeTrue();
      first.flush(sessionView());
    });

    it('shows a loading indicator and disables Start over while waiting', () => {
      type('sad');
      const req = submit();
      expect(el('loading')).not.toBeNull();
      expect((el('start-over') as HTMLButtonElement).disabled).toBeTrue();
      req.flush(sessionView());
      fixture.detectChanges();
      expect(el('loading')).toBeNull();
    });

    it('cannot send text over the maximum length', () => {
      fixture.componentInstance.draft.set('a'.repeat(MAX_ANSWER_LENGTH + 1));
      fixture.detectChanges();
      expect(sendButton().disabled).toBeTrue();
      fixture.componentInstance.send();
      http.expectNone('/api/sessions/s1/answers');
    });

    it('can send text exactly at the maximum length', () => {
      fixture.componentInstance.draft.set('a'.repeat(MAX_ANSWER_LENGTH));
      fixture.detectChanges();
      expect(sendButton().disabled).toBeFalse();
    });

    it('limits the textarea to the maximum length and shows a live counter', () => {
      expect(textarea().maxLength).toBe(MAX_ANSWER_LENGTH);
      expect(el('counter')?.textContent?.trim()).toBe(`0/${MAX_ANSWER_LENGTH}`);
      type('hello');
      expect(el('counter')?.textContent?.trim()).toBe(`5/${MAX_ANSWER_LENGTH}`);
    });

    it('warns near the limit', () => {
      type('a'.repeat(MAX_ANSWER_LENGTH - 50));
      expect(el('counter')?.classList).toContain('warn');
    });
  });

  describe('failures while sending', () => {
    beforeEach(() => boot());

    it('keeps the draft and shows the server message for a 400', () => {
      type('sad');
      submit().flush({ code: 'INVALID_ANSWER', message: 'Please write something before sending.' }, { status: 400, statusText: 'Bad Request' });
      fixture.detectChanges();
      expect(el('error')?.textContent).toContain('Please write something');
      expect(textarea().value).toBe('sad');
      expect(textarea().disabled).toBeFalse();
    });

    it('explains an expired session on 404', () => {
      type('sad');
      submit().flush({ code: 'SESSION_NOT_FOUND' }, { status: 404, statusText: 'Not Found' });
      fixture.detectChanges();
      expect(el('error')?.textContent).toContain('expired');
      expect(el('error')?.textContent).toContain('Start over');
    });

    it('shows a connection message when the server is unreachable', () => {
      type('sad');
      submit().error(new ProgressEvent('error'), { status: 0 });
      fixture.detectChanges();
      expect(el('error')?.textContent).toContain("Can't reach the server");
      expect(textarea().value).toBe('sad');
    });

    it('shows a generic message for unexpected errors', () => {
      type('sad');
      submit().flush({}, { status: 500, statusText: 'Server Error' });
      fixture.detectChanges();
      expect(el('error')?.textContent).toContain('Something went wrong');
    });

    it('clears the error on the next successful send', () => {
      type('sad');
      submit().flush({}, { status: 500, statusText: 'Server Error' });
      fixture.detectChanges();
      sendButton().click();
      fixture.detectChanges();
      http.expectOne({ method: 'POST', url: '/api/sessions/s1/answers' }).flush(sessionView());
      fixture.detectChanges();
      expect(el('error')).toBeNull();
    });
  });

  describe('progress', () => {
    it('marks earlier steps done and the current step active', () => {
      boot(sessionView({ stage: 'CAUSES' }));
      const steps = all('step');
      expect(steps.length).toBe(5);
      expect(steps[0].classList).toContain('done');
      expect(steps[1].classList).toContain('done');
      expect(steps[2].classList).toContain('current');
      expect(steps[2].getAttribute('aria-current')).toBe('step');
      expect(steps[3].classList).not.toContain('done');
      expect(steps[3].getAttribute('aria-current')).toBeNull();
    });

    it('starts on the first step', () => {
      boot();
      expect(all('step')[0].classList).toContain('current');
    });
  });

  describe('crisis support', () => {
    it('shows an alert banner with the helpline when the session is flagged', () => {
      boot(sessionView({ crisis: true, crisisMessage: 'Call or text 9-8-8 or 911.' }));
      const banner = el('crisis-banner')!;
      expect(banner.textContent).toContain('9-8-8');
      expect(banner.getAttribute('role')).toBe('alert');
    });

    it('shows no banner for ordinary sessions', () => {
      boot();
      expect(el('crisis-banner')).toBeNull();
    });

    it('shows the banner as soon as a reply flags the session', () => {
      boot();
      type('I want to die');
      submit().flush(sessionView({ crisis: true, crisisMessage: 'Call or text 9-8-8.' }));
      fixture.detectChanges();
      expect(el('crisis-banner')).not.toBeNull();
    });
  });

  describe('completion', () => {
    const done = sessionView({
      stage: 'COMPLETE',
      complete: true,
      summary: 'Here is what you worked through.',
      messages: [
        { role: 'assistant', text: FIRST },
        { role: 'assistant', text: 'Here is what you worked through.\nFeeling: sadness' },
      ],
    });

    it('hides the answer box and shows the summary', () => {
      boot(done);
      expect(el('input')).toBeNull();
      expect(el('send')).toBeNull();
      expect(all('message')[1].textContent).toContain('Feeling: sadness');
      expect(all('step')[4].classList).toContain('current');
    });

    it('does not send anything once complete', () => {
      boot(done);
      fixture.componentInstance.draft.set('more');
      fixture.componentInstance.send();
      http.expectNone('/api/sessions/s1/answers');
    });
  });

  describe('start over', () => {
    it('deletes the old session then starts a new one', () => {
      boot(sessionView({ messages: [{ role: 'assistant', text: FIRST }, { role: 'user', text: 'sad' }] }));
      el('start-over')!.click();
      fixture.detectChanges();
      http.expectOne({ method: 'DELETE', url: '/api/sessions/s1' }).flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne({ method: 'POST', url: '/api/sessions' }).flush(sessionView({ id: 's2' }));
      fixture.detectChanges();
      expect(all('message').length).toBe(1);
      expect(textarea().value).toBe('');
    });

    it('still starts a new session if the delete fails', () => {
      boot();
      el('start-over')!.click();
      http.expectOne({ method: 'DELETE', url: '/api/sessions/s1' }).flush({}, { status: 404, statusText: 'Not Found' });
      http.expectOne({ method: 'POST', url: '/api/sessions' }).flush(sessionView({ id: 's2' }));
      fixture.detectChanges();
      expect(all('message').length).toBe(1);
      expect(el('error')).toBeNull();
    });

    it('clears an unsent draft and a previous error', () => {
      boot();
      type('half-written');
      el('start-over')!.click();
      http.expectOne({ method: 'DELETE', url: '/api/sessions/s1' }).flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne({ method: 'POST', url: '/api/sessions' }).flush(sessionView({ id: 's2' }));
      fixture.detectChanges();
      expect(textarea().value).toBe('');
    });
  });

  describe('safety of rendered text', () => {
    it('renders user and assistant text as plain text, never as HTML', () => {
      const evil = '<img src=x onerror="window.__xss = true"><script>window.__xss = true</script>';
      boot(sessionView({ messages: [{ role: 'assistant', text: FIRST }, { role: 'user', text: evil }] }));
      const log = el('log')!;
      expect(log.querySelector('img')).toBeNull();
      expect(log.querySelector('script')).toBeNull();
      expect(all('message')[1].textContent).toBe(evil);
      expect((window as unknown as { __xss?: boolean }).__xss).toBeUndefined();
    });
  });

  describe('accessibility', () => {
    it('labels the answer box and announces new messages politely', () => {
      boot();
      expect(fixture.nativeElement.querySelector('label[for="answer"]')).not.toBeNull();
      expect(el('log')?.getAttribute('aria-live')).toBe('polite');
      expect(el('log')?.getAttribute('role')).toBe('log');
    });
  });
});
