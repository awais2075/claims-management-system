import { Component, computed, input } from '@angular/core';
import { label, statusTone } from './format';

@Component({
  selector: 'app-status',
  template: `<span class="badge" [class]="'badge tone-' + tone()">{{ text() }}</span>`,
})
export class StatusBadge {
  readonly status = input.required<string>();
  readonly name = input<string>();
  protected readonly tone = computed(() => statusTone(this.status()));
  protected readonly text = computed(() => this.name() || label(this.status()));
}
