import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, OnInit, ViewChild, computed, inject, signal } from '@angular/core';
import { ApiError, MAX_ANSWER_LENGTH, SessionView, STEPS } from './models';
import { ThoughtComberService } from './thought-comber.service';

@Component({
  selector: 'app-chat',
  standalone: true,
  templateUrl: './chat.component.html',
  styleUrl: './chat.component.css',
})
export class ChatComponent implements OnInit {
  private readonly api = inject(ThoughtComberService);

  readonly maxLength = MAX_ANSWER_LENGTH;
  readonly steps = STEPS;

  readonly session = signal<SessionView | null>(null);
  readonly draft = signal('');
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  readonly stepIndex = computed(() => {
    const s = this.session();
    return s ? this.steps.findIndex((step) => step.stage === s.stage) : -1;
  });

  readonly canSend = computed(() => {
    const s = this.session();
    const text = this.draft();
    return !!s && !s.complete && !this.loading() && text.trim().length > 0 && text.length <= this.maxLength;
  });

  @ViewChild('log') private log?: ElementRef<HTMLElement>;
  @ViewChild('input') private input?: ElementRef<HTMLTextAreaElement>;

  ngOnInit(): void {
    this.begin();
  }

  begin(): void {
    this.loading.set(true);
    this.error.set(null);
    this.draft.set('');
    this.api.start().subscribe({
      next: (view) => {
        this.session.set(view);
        this.loading.set(false);
        this.afterUpdate();
      },
      error: () => {
        this.loading.set(false);
        this.error.set("Couldn't start a session. Please check your connection and try again.");
      },
    });
  }

  send(): void {
    const s = this.session();
    const text = this.draft().trim();
    if (!s || s.complete || this.loading() || !text || text.length > this.maxLength) {
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.api.answer(s.id, text).subscribe({
      next: (view) => {
        this.session.set(view);
        this.draft.set('');
        this.loading.set(false);
        this.afterUpdate();
      },
      // The draft is kept so a failed send never loses what the user wrote.
      error: (e: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(this.describe(e));
      },
    });
  }

  startOver(): void {
    const old = this.session();
    this.error.set(null);
    this.draft.set('');
    if (!old) {
      this.begin();
      return;
    }
    this.loading.set(true);
    // Ask the server to forget the old session, but start fresh even if that call fails.
    this.api.end(old.id).subscribe({
      next: () => this.begin(),
      error: () => this.begin(),
    });
  }

  onSubmit(event: Event): void {
    event.preventDefault();
    this.send();
  }

  onInput(event: Event): void {
    this.draft.set((event.target as HTMLTextAreaElement).value);
  }

  onKeydown(event: KeyboardEvent): void {
    // Enter sends; Shift+Enter adds a new line; Enter while composing (IME, e.g. Mandarin) is left alone.
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
      event.preventDefault();
      this.send();
    }
  }

  private describe(e: HttpErrorResponse): string {
    if (e.status === 0) {
      return "Can't reach the server. Check your connection and try again.";
    }
    if (e.status === 404) {
      return 'This session has expired. Choose "Start over" to begin a new one.';
    }
    const body = e.error as Partial<ApiError> | null;
    if (e.status === 400 && body?.message) {
      return body.message;
    }
    return 'Something went wrong. Please try again.';
  }

  private afterUpdate(): void {
    setTimeout(() => {
      const el = this.log?.nativeElement;
      if (el) {
        el.scrollTop = el.scrollHeight;
      }
      this.input?.nativeElement.focus();
    });
  }
}
