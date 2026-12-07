import { Component } from '@angular/core';
import { ChatComponent } from './chat.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [ChatComponent],
  template: `
    <main class="shell">
      <h1>Thought Comber</h1>
      <p class="tagline">A guided way to sort through how you're feeling.</p>
      <app-chat />
    </main>
  `,
})
export class AppComponent {}
