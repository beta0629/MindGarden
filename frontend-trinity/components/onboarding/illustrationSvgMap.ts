import illustrationSvgData from "./illustrationSvgData.json";

function asSvgString(mod: unknown): string {
  if (typeof mod === "string") {
    return mod;
  }
  if (mod && typeof mod === "object" && "default" in (mod as object)) {
    return asSvgString((mod as { default: unknown }).default);
  }
  return "";
}

/** displayStep(1–6) → 인라인 SVG 마크업 (번들 JSON, 외부 요청 0) */
export const ONBOARDING_STEP_ILLUSTRATION_SVGS: Record<number, string> = {
  1: asSvgString(illustrationSvgData["1"]),
  2: asSvgString(illustrationSvgData["2"]),
  3: asSvgString(illustrationSvgData["3"]),
  4: asSvgString(illustrationSvgData["4"]),
  5: asSvgString(illustrationSvgData["5"]),
  6: asSvgString(illustrationSvgData["6"]),
};

/** MOTION.md 총 재생 시간(ms). 앞 진입 1회 후 정지. */
export const ONBOARDING_ILLUSTRATION_PLAY_MS: Record<number, number> = {
  1: 680,
  2: 720,
  3: 760,
  4: 260,
  5: 740,
  6: 780,
};

/**
 * 데스크톱·모바일 동시 마운트 시 SVG symbol id 충돌을 막기 위해 suffix를 붙인다.
 */
export function uniquifySvgIds(svgMarkup: string, suffix: string): string {
  const markup = asSvgString(svgMarkup);
  if (!markup || !suffix) {
    return markup;
  }
  return markup
    .replace(/\bid="([^"]+)"/g, `id="$1-${suffix}"`)
    .replace(/\bhref="#([^"]+)"/g, `href="#$1-${suffix}"`)
    .replace(/\bxlink:href="#([^"]+)"/g, `xlink:href="#$1-${suffix}"`)
    .replace(/url\(#([^)]+)\)/g, `url(#$1-${suffix})`);
}
