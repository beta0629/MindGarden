import { scrollOnboardingToTop } from "../../utils/scrollOnboardingToTop";

describe("scrollOnboardingToTop", () => {
  it("window.scrollTo(0)과 scrollingElement·main scrollTop을 0으로 만든다", () => {
    const scrollTo = jest.fn();
    window.scrollTo = scrollTo;

    Object.defineProperty(document, "scrollingElement", {
      configurable: true,
      value: { scrollTop: 226 },
    });
    document.documentElement.scrollTop = 226;
    document.body.scrollTop = 226;

    const main = document.createElement("main");
    main.className = "overflow-y-auto";
    main.scrollTop = 120;
    document.body.appendChild(main);

    scrollOnboardingToTop();

    expect(scrollTo).toHaveBeenCalledWith({ top: 0, left: 0, behavior: "auto" });
    expect(document.scrollingElement?.scrollTop).toBe(0);
    expect(document.documentElement.scrollTop).toBe(0);
    expect(document.body.scrollTop).toBe(0);
    expect(main.scrollTop).toBe(0);

    main.remove();
  });
});
