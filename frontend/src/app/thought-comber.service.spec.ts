import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SessionView } from './models';
import { ThoughtComberService } from './thought-comber.service';

const view: SessionView = {
  id: 'abc',
  stage: 'FEELING',
  prompt: 'How have you been feeling recently?',
  messages: [],
  candidateEmotions: [],
  causes: [],
  solutions: [],
  crisis: false,
  complete: false,
  disclaimer: 'x',
};

describe('ThoughtComberService', () => {
  let service: ThoughtComberService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(ThoughtComberService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('start() POSTs to /api/sessions and returns the view', () => {
    let result: SessionView | undefined;
    service.start().subscribe((v) => (result = v));
    const req = http.expectOne('/api/sessions');
    expect(req.request.method).toBe('POST');
    req.flush(view);
    expect(result).toEqual(view);
  });

  it('answer() POSTs the text to the session answers endpoint', () => {
    service.answer('abc', 'I feel sad').subscribe();
    const req = http.expectOne('/api/sessions/abc/answers');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ text: 'I feel sad' });
    req.flush(view);
  });

  it('answer() sends the text untouched, including markup and unicode', () => {
    const text = '<b>工作压力</b> & "quotes" 😔';
    service.answer('abc', text).subscribe();
    const req = http.expectOne('/api/sessions/abc/answers');
    expect(req.request.body.text).toBe(text);
    req.flush(view);
  });

  it('encodes the session id in the URL', () => {
    service.get('a/b c').subscribe();
    http.expectOne('/api/sessions/a%2Fb%20c').flush(view);
  });

  it('get() issues a GET', () => {
    service.get('abc').subscribe();
    const req = http.expectOne('/api/sessions/abc');
    expect(req.request.method).toBe('GET');
    req.flush(view);
  });

  it('end() issues a DELETE', () => {
    let done = false;
    service.end('abc').subscribe(() => (done = true));
    const req = http.expectOne('/api/sessions/abc');
    expect(req.request.method).toBe('DELETE');
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(done).toBeTrue();
  });

  it('propagates HTTP errors to the caller', () => {
    let status = 0;
    service.answer('abc', 'x').subscribe({ error: (e) => (status = e.status) });
    http.expectOne('/api/sessions/abc/answers').flush({ code: 'INVALID_ANSWER' }, { status: 400, statusText: 'Bad Request' });
    expect(status).toBe(400);
  });
});
