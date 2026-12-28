import React from 'react';
import { render, screen } from '@testing-library/react';
import fs from 'fs';
import path from 'path';
import PackageOptionInlineLabel from '../PackageOptionInlineLabel';

describe('PackageOptionInlineLabel', () => {
  test('이름과 메타를 분리된 DOM으로 그리고 짧은 이름은 그대로 보인다', () => {
    render(
      <PackageOptionInlineLabel name="표준 패키지" meta="(5회, 300,000원)" />
    );

    const nameEl = document.querySelector('.mg-v2-package-option-inline__name');
    const metaEl = document.querySelector('.mg-v2-package-option-inline__meta');
    expect(nameEl).toHaveTextContent('표준 패키지');
    expect(metaEl).toHaveTextContent('(5회, 300,000원)');
    expect(nameEl.textContent).toBe('표준 패키지');
    expect(metaEl.textContent).toBe('(5회, 300,000원)');
    expect(metaEl.textContent.startsWith(' ')).toBe(false);
  });

  test('메타가 없으면 이름만 렌더한다', () => {
    render(<PackageOptionInlineLabel name="단회기" />);
    expect(screen.getByText('단회기')).toBeInTheDocument();
    expect(document.querySelector('.mg-v2-package-option-inline__meta')).toBeNull();
  });

  test('칸이 메타보다 좁으면 전체 문구를 한 span으로 표시한다', () => {
    const clientWidthSpy = jest.spyOn(HTMLElement.prototype, 'clientWidth', 'get')
      .mockReturnValue(40);
    const scrollWidthSpy = jest.spyOn(HTMLElement.prototype, 'scrollWidth', 'get')
      .mockImplementation(function mockScrollWidth() {
        if (this.classList && this.classList.contains('mg-v2-package-option-inline__meta')) {
          return 120;
        }
        return 40;
      });

    render(
      <PackageOptionInlineLabel name="아주 긴 패키지 이름" meta="(5회, 300,000원)" />
    );

    const wrapper = document.querySelector('.mg-v2-package-option-inline');
    expect(wrapper.classList.contains('mg-v2-package-option-inline--collapsed')).toBe(true);
    expect(wrapper.querySelector('.mg-v2-package-option-inline__full')).not.toBeNull();
    expect(wrapper.querySelector('.mg-v2-package-option-inline__name')).toBeNull();
    expect(wrapper.querySelector('.mg-v2-package-option-inline__meta')).toBeNull();
    expect(wrapper.textContent).toBe('아주 긴 패키지 이름 (5회, 300,000원)');

    clientWidthSpy.mockRestore();
    scrollWidthSpy.mockRestore();
  });

  test('collapsed 이후 meta가 바뀌면 다시 측정해 펼칠 수 있다', () => {
    const clientWidthSpy = jest.spyOn(HTMLElement.prototype, 'clientWidth', 'get')
      .mockReturnValue(80);
    const scrollWidthSpy = jest.spyOn(HTMLElement.prototype, 'scrollWidth', 'get')
      .mockImplementation(function mockScrollWidth() {
        if (this.classList && this.classList.contains('mg-v2-package-option-inline__meta')) {
          return this.textContent && this.textContent.includes('300,000') ? 120 : 40;
        }
        return 80;
      });

    const { rerender } = render(
      <PackageOptionInlineLabel name="패키지" meta="(5회, 300,000원)" />
    );
    expect(
      document.querySelector('.mg-v2-package-option-inline')
        .classList.contains('mg-v2-package-option-inline--collapsed')
    ).toBe(true);

    rerender(<PackageOptionInlineLabel name="패키지" meta="(1회, 1원)" />);
    const wrapper = document.querySelector('.mg-v2-package-option-inline');
    expect(wrapper.classList.contains('mg-v2-package-option-inline--collapsed')).toBe(false);
    expect(wrapper.querySelector('.mg-v2-package-option-inline__meta')).not.toBeNull();

    clientWidthSpy.mockRestore();
    scrollWidthSpy.mockRestore();
  });

  test('매핑 패키지 그리드 content 폭이 240px 미만이면 collapse 하지 않는다', () => {
    const clientWidthSpy = jest.spyOn(HTMLElement.prototype, 'clientWidth', 'get')
      .mockReturnValue(40);
    const scrollWidthSpy = jest.spyOn(HTMLElement.prototype, 'scrollWidth', 'get')
      .mockImplementation(function mockScrollWidth() {
        if (this.classList && this.classList.contains('mg-v2-package-option-inline__meta')) {
          return 120;
        }
        return 40;
      });

    render(
      <div className="mg-v2-mapping-creation-modal__package-select">
        <PackageOptionInlineLabel name="아주 긴 패키지 이름" meta="(5회, 300,000원)" />
      </div>
    );

    const wrapper = document.querySelector('.mg-v2-package-option-inline');
    expect(wrapper.classList.contains('mg-v2-package-option-inline--collapsed')).toBe(false);
    expect(wrapper.querySelector('.mg-v2-package-option-inline__full')).toBeNull();
    expect(wrapper.querySelector('.mg-v2-package-option-inline__name')).not.toBeNull();
    expect(wrapper.querySelector('.mg-v2-package-option-inline__meta')).toHaveTextContent('(5회, 300,000원)');

    clientWidthSpy.mockRestore();
    scrollWidthSpy.mockRestore();
  });

  test('CSS: 한 줄·min-width 0·이름 ellipsis·메타 고정', () => {
    const cssPath = path.resolve(__dirname, '../PackageOptionInlineLabel.css');
    const css = fs.readFileSync(cssPath, 'utf8');

    expect(css).toMatch(/\.mg-v2-package-option-inline\s*\{[^}]*min-width:\s*0/s);
    expect(css).toMatch(/\.mg-v2-package-option-inline\s*\{[^}]*white-space:\s*nowrap/s);
    expect(css).toMatch(/\.mg-v2-package-option-inline\s*\{[^}]*overflow:\s*hidden/s);
    expect(css).toMatch(
      /\.mg-v2-package-option-inline\s*\{[^}]*(?:column-gap|gap):\s*var\(--mg-v2-space-1\)/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-inline__name\s*\{[^}]*text-overflow:\s*ellipsis/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-inline__name\s*\{[^}]*min-width:\s*0/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-inline__name\s*\{[^}]*flex:\s*0 1 auto/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-inline__meta\s*\{[^}]*flex:\s*0 0 auto/s
    );
    expect(css).not.toMatch(
      /\.mg-v2-package-option-inline__meta\s*\{[^}]*text-overflow:\s*ellipsis/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-inline__full\s*\{[^}]*text-overflow:\s*ellipsis/s
    );
    expect(css).not.toMatch(/#[0-9a-fA-F]{3,8}\b/);
  });
});
