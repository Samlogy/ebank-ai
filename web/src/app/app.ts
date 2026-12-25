import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth/auth.service';

@Component({
  imports: [RouterLink, RouterOutlet],
  selector: 'app-root',
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly isCustomer = computed(() => !!this.auth.user()?.roles.includes('CUSTOMER'));
  protected readonly logoutFailed = signal(false);

  protected logout(): void {
    this.logoutFailed.set(false);
    this.auth.logout().subscribe({ error: () => this.logoutFailed.set(true) });
  }
}
