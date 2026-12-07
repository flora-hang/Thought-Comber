import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SessionView } from './models';

@Injectable({ providedIn: 'root' })
export class ThoughtComberService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/sessions';

  start(): Observable<SessionView> {
    return this.http.post<SessionView>(this.base, {});
  }

  get(id: string): Observable<SessionView> {
    return this.http.get<SessionView>(`${this.base}/${encodeURIComponent(id)}`);
  }

  answer(id: string, text: string): Observable<SessionView> {
    return this.http.post<SessionView>(`${this.base}/${encodeURIComponent(id)}/answers`, { text });
  }

  end(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${encodeURIComponent(id)}`);
  }
}
