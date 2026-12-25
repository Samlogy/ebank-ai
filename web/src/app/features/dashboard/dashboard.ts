import { Component, inject } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-dashboard',
  template: `<h1>Bonjour {{ user()?.username }}</h1>`,
})
export class Dashboard {
  protected readonly user = inject(AuthService).user;
}
