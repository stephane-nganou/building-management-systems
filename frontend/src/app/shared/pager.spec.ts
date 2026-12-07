import { Component, computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { Page } from '../core/models';
import { Pager } from './pager';

/** A list of `total` rows the server answers 50 at a time, at the host's offset. */
@Component({
  imports: [Pager],
  template: `<bms-pager [page]="page()" [(offset)]="offset" />`,
})
class Host {
  readonly total = signal(120);
  readonly offset = signal(0);
  readonly page = computed<Page<number>>(() => {
    const count = Math.max(0, Math.min(50, this.total() - this.offset()));
    return { items: Array(count).fill(0), total: this.total(), limit: 50, offset: this.offset() };
  });
}

describe('Pager', () => {
  beforeEach(() => {
    localStorage.setItem('bms.language', 'en');
    TestBed.resetTestingModule();
  });

  function render() {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const buttons = () => element.querySelectorAll('button');
    const range = () => element.querySelector('[data-testid="pager-range"]')?.textContent?.trim();
    const click = (index: number) => {
      buttons()[index].click();
      fixture.detectChanges();
    };
    return { fixture, element, buttons, range, click };
  }

  it('shows the rows on screen and steps a page at a time', () => {
    const { fixture, buttons, range, click } = render();

    expect(range()).toBe('1–50 of 120');
    expect(buttons()[0].disabled).toBe(true);

    click(1);
    click(1);
    expect(fixture.componentInstance.offset()).toBe(100);
    expect(range()).toBe('101–120 of 120');
    expect(buttons()[1].disabled).toBe(true);

    click(0);
    expect(range()).toBe('51–100 of 120');
  });

  it('steps back from an offset between pages without passing the start', () => {
    const { fixture, range, click } = render();
    fixture.componentInstance.offset.set(30);
    fixture.detectChanges();

    expect(range()).toBe('31–80 of 120');
    click(0);
    expect(fixture.componentInstance.offset()).toBe(0);
  });

  it('steps back a page once the one on screen has emptied', () => {
    const { fixture, range } = render();
    fixture.componentInstance.offset.set(100);
    fixture.detectChanges();

    // The last rows of the last page are deleted.
    fixture.componentInstance.total.set(100);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(fixture.componentInstance.offset()).toBe(50);
    expect(range()).toBe('51–100 of 100');
  });

  it('is hidden while the whole list fits on one page', () => {
    const { fixture, element } = render();
    fixture.componentInstance.total.set(50);
    fixture.detectChanges();

    expect(element.querySelector('nav')).toBeNull();
  });
});
