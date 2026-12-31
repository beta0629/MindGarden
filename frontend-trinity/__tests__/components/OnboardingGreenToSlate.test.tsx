/**
 * 온보딩 녹색→slate 토큰 교체 회귀: 지정 4곳만 검사
 */
import fs from "fs";
import path from "path";

const trinityPkgDir = path.join(__dirname, "../..");

function read(rel: string) {
  return fs.readFileSync(path.join(trinityPkgDir, rel), "utf8");
}

describe("onboarding green → slate (4 targets)", () => {
  it("welcome lock uses slate, not green utility", () => {
    const src = read("components/onboarding/OnboardingWelcome.tsx");
    expect(src).toMatch(/text-slate-700/);
    expect(src).not.toMatch(/text-green-/);
  });

  it("step1 progressive checkmark uses cs-slate-700", () => {
    const css = read("styles/components/progressive-input-field.css");
    expect(css).toMatch(
      /\.trinity-progressive-field__checkmark[\s\S]*?background-color:\s*var\(--cs-slate-700\)/
    );
    expect(css).not.toMatch(
      /\.trinity-progressive-field__checkmark[\s\S]*?background-color:\s*var\(--color-success\)/
    );
  });

  it("pricing feature check uses cs-slate tokens", () => {
    const css = read("styles/components/onboarding-pricing-v2.css");
    expect(css).toMatch(
      /\.trinity-pricing-card__check\s*\{[^}]*color:\s*var\(--cs-slate-700\)/
    );
    expect(css).not.toMatch(
      /\.trinity-pricing-card__check\s*\{[^}]*color:\s*var\(--color-success\)/
    );
  });

  it("step6 completion box uses slate tokens (no green border/fill)", () => {
    const css = read("styles/components/onboarding.css");
    expect(css).toMatch(
      /\.trinity-onboarding__success\s*\{[^}]*background-color:\s*var\(--cs-slate-100\)/
    );
    expect(css).toMatch(
      /\.trinity-onboarding__success\s*\{[^}]*border:\s*1px solid var\(--cs-slate-300\)/
    );
    expect(css).toMatch(
      /\.trinity-onboarding__success-detail\s*\{[^}]*color:\s*var\(--cs-slate-700\)/
    );
    expect(css).not.toMatch(/rgba\(52,\s*199,\s*89/);
  });
});
