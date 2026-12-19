"use client";

import Image from "next/image";
import Link from "next/link";
import { createContext, useContext, useEffect, useRef, useState, type KeyboardEvent } from "react";
import {
  ArrowDownIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  BookOpenTextIcon,
  CaretDownIcon,
  ChartLineUpIcon,
  CheckCircleIcon,
  ClipboardTextIcon,
  GlobeIcon,
  HeartbeatIcon,
  ListIcon,
  PlayCircleIcon,
  PlusIcon,
  WarningCircleIcon,
  XIcon,
} from "@phosphor-icons/react";
import {
  chdrCapabilities,
  languageKeys,
  languages,
  milestones,
  portalPreviews,
  questions,
  sections,
  trust,
  walkthroughSteps,
  type Language,
} from "./content";

import { landingText } from "./translations";

const startHref = "/login";
const PageLanguage = createContext<Language>("en");

function useText() {
  const language = useContext(PageLanguage);
  return (message: string) => landingText(language, message);
}

function Brand() {
  const t = useText();
  return (
    <Link href="/" className="land-brand" aria-label={t("Adhya home")}>
      <Image src="/assets/aadhya-mark.png" alt="" width={39} height={39} />
      <span>ADHYA</span>
    </Link>
  );
}

function GetStarted({ arrow = true }: { arrow?: boolean }) {
  const t = useText();
  return (
    <Link className="land-button land-primary" href={startHref}>
      {t("Get started")} {arrow && <ArrowRightIcon size={19} />}
    </Link>
  );
}

function LanguageOptions({
  language,
  onChange,
  groupLabel = "Family CHDR preview language",
}: {
  language: Language;
  onChange: (language: Language) => void;
  groupLabel?: string;
}) {
  const t = useText();
  return (
    <div className="land-language-options" role="group" aria-label={t(groupLabel)}>
      {languageKeys.map((key) => (
        <button
          type="button"
          key={key}
          lang={key}
          aria-pressed={language === key}
          onClick={() => onChange(key)}
        >
          {languages[key].name}
        </button>
      ))}
    </div>
  );
}

function Header({
  language,
  onChange,
}: {
  language: Language;
  onChange: (language: Language) => void;
}) {
  const t = useText();
  const languageMenu = useRef<HTMLDetailsElement>(null);
  const mobileMenu = useRef<HTMLDetailsElement>(null);
  useEffect(() => {
    function dismiss(event: PointerEvent) {
      if (!(event.target instanceof Node)) return;
      for (const menu of [languageMenu.current, mobileMenu.current]) {
        if (menu?.open && !menu.contains(event.target)) menu.open = false;
      }
    }
    function escape(event: globalThis.KeyboardEvent) {
      if (event.key !== "Escape") return;
      for (const menu of [languageMenu.current, mobileMenu.current]) {
        if (!menu?.open) continue;
        menu.open = false;
        menu.querySelector("summary")?.focus();
      }
    }
    document.addEventListener("pointerdown", dismiss);
    document.addEventListener("keydown", escape);
    return () => {
      document.removeEventListener("pointerdown", dismiss);
      document.removeEventListener("keydown", escape);
    };
  }, []);

  return (
    <header className="land-header">
      <div className="land-frame land-nav">
        <Brand />
        <nav className="land-nav-links" aria-label={t("Main navigation")}>
          {sections.map(([id, label]) => (
            <a key={id} href={`#${id}`}>
              {t(label)}
            </a>
          ))}
        </nav>
        <div className="land-nav-actions">
          <details className="land-language" ref={languageMenu}>
            <summary aria-label={t("Page language")}>
              <GlobeIcon size={18} />
              <span lang={language}>{languages[language].name}</span>
              <CaretDownIcon size={12} />
            </summary>
            <div className="land-popover">
              <LanguageOptions
                language={language}
                groupLabel="Page language"
                onChange={(next) => {
                  onChange(next);
                  if (languageMenu.current) {
                    languageMenu.current.open = false;
                    languageMenu.current.querySelector("summary")?.focus();
                  }
                }}
              />
            </div>
          </details>
          <div className="land-header-cta">
            <GetStarted arrow={false} />
          </div>
          <details className="land-mobile-menu" ref={mobileMenu}>
            <summary aria-label={t("Open navigation")}>
              <ListIcon size={23} />
            </summary>
            <nav className="land-popover land-mobile-links" aria-label={t("Mobile navigation")}>
              {sections.map(([id, label]) => (
                <a
                  key={id}
                  href={`#${id}`}
                  onClick={() => {
                    if (mobileMenu.current) mobileMenu.current.open = false;
                  }}
                >
                  {t(label)}
                </a>
              ))}
              <GetStarted />
            </nav>
          </details>
        </div>
      </div>
    </header>
  );
}

function Hero({ onWalkthrough }: { onWalkthrough: () => void }) {
  const t = useText();
  return (
    <section className="land-hero" id="overview" aria-labelledby="hero-title" tabIndex={-1}>
      <div className="land-frame land-hero-grid">
        <div className="land-hero-copy">
          <p className="land-eyebrow">
            <HeartbeatIcon size={18} /> {t("Maternal & child health")}
          </p>
          <h1 id="hero-title">
            {t("Care that grows")} <em>{t("with your family.")}</em>
          </h1>
          <p className="land-hero-summary">
            {t(
              "From pregnancy through age five, Adhya connects families, clinicians, midwives and health administrators around a shared care journey.",
            )}
          </p>
          <div className="land-cta-row">
            <GetStarted />
            <button className="land-button land-secondary" type="button" onClick={onWalkthrough}>
              <PlayCircleIcon size={22} /> {t("See how it works")}
            </button>
          </div>
          <a className="land-hero-link" href="#care-portals">
            {t("Explore the care portals")} <ArrowDownIcon size={16} />
          </a>
        </div>
        <div className="land-hero-art">
          <Image
            src="/assets/landing-maternal.webp"
            alt={t("An illustrated mother holding her smiling child under a blush courtyard arch.")}
            width={1440}
            height={1080}
            sizes="(max-width: 800px) 94vw, (max-width: 1344px) 48vw, 620px"
            preload
          />
          <a className="land-art-note" href="#chdr-growth">
            <span className="land-tile">
              <BookOpenTextIcon size={23} weight="duotone" />
            </span>
            <span>
              <strong>{t("Family CHDR")}</strong>
              <small>{t("Birth to 60 months")}</small>
            </span>
            <ArrowRightIcon className="land-note-arrow" size={16} />
          </a>
        </div>
      </div>
    </section>
  );
}

function tabKeys(
  event: KeyboardEvent<HTMLElement>,
  index: number,
  count: number,
  choose: (next: number) => void,
) {
  let next: number;
  switch (event.key) {
    case "ArrowRight":
      next = (index + 1) % count;
      break;
    case "ArrowLeft":
      next = (index + count - 1) % count;
      break;
    case "Home":
      next = 0;
      break;
    case "End":
      next = count - 1;
      break;
    default:
      return;
  }
  event.preventDefault();
  event.currentTarget.querySelectorAll<HTMLButtonElement>('[role="tab"]')[next]?.focus();
  choose(next);
}

type PreviewState = "ready" | "loading" | "empty" | "error";

function Portals() {
  const t = useText();
  const [selected, setSelected] = useState(0);
  const [state, setState] = useState<PreviewState>("ready");
  const portal = portalPreviews[selected]!;
  function choose(next: number) {
    setSelected(next);
    setState("ready");
  }
  useEffect(() => {
    if (state !== "loading") return;
    const timer = window.setTimeout(() => setState("ready"), 750);
    return () => window.clearTimeout(timer);
  }, [state]);

  return (
    <section
      className="land-section land-portals"
      id="care-portals"
      aria-labelledby="portals-title"
    >
      <div className="land-frame">
        <header className="land-section-heading" data-land-reveal>
          <p className="land-kicker">{t("Care portals")}</p>
          <h2 id="portals-title">{t("One platform. Four ways to care.")}</h2>
          <p>{t("Each role has a workspace for the records and tasks relevant to its work.")}</p>
        </header>
        <div
          className="land-role-tabs"
          role="tablist"
          aria-label={t("Care portals")}
          onKeyDown={(event) => tabKeys(event, selected, portalPreviews.length, choose)}
        >
          {portalPreviews.map((item, index) => (
            <button
              type="button"
              key={item.id}
              id={`portal-tab-${item.id}`}
              role="tab"
              tabIndex={selected === index ? 0 : -1}
              aria-selected={selected === index}
              aria-controls="portal-preview"
              onClick={() => choose(index)}
            >
              <item.icon size={23} weight="duotone" />
              {t(item.label)}
            </button>
          ))}
        </div>
        <div
          className="land-portal-panel"
          id="portal-preview"
          role="tabpanel"
          aria-labelledby={`portal-tab-${portal.id}`}
          tabIndex={0}
        >
          <div className="land-portal-copy land-swap" key={portal.id}>
            <span className={`land-portrait land-portrait-${portal.id}`} aria-hidden="true" />
            <h3>{t(portal.heading)}</h3>
            <p>{t(portal.description)}</p>
            <ul>
              {portal.capabilities.map((item) => (
                <li key={item}>
                  <CheckCircleIcon size={19} weight="duotone" /> {t(item)}
                </li>
              ))}
            </ul>
          </div>
          <div className="land-preview">
            <div className="land-preview-bar">
              <span>
                <portal.icon size={17} /> {t(portal.workspace)}
              </span>
              <label>
                <span className="sr-only">{t("Preview state")}</span>
                <select
                  value={state}
                  onChange={(event) => setState(event.target.value as PreviewState)}
                >
                  <option value="ready">{t("Example view")}</option>
                  <option value="loading">{t("Loading preview")}</option>
                  <option value="empty">{t("Empty record")}</option>
                  <option value="error">{t("Unavailable")}</option>
                </select>
              </label>
            </div>
            <div className="land-preview-body" aria-live="polite" aria-busy={state === "loading"}>
              {state === "loading" ? (
                <div className="land-skeleton" role="status">
                  <span>{t("Loading preview…")}</span>
                  <i />
                  <i />
                  <i />
                </div>
              ) : state === "empty" || state === "error" ? (
                <div className="land-preview-message">
                  {state === "empty" ? (
                    <ClipboardTextIcon size={30} weight="duotone" />
                  ) : (
                    <WarningCircleIcon size={30} weight="duotone" />
                  )}
                  <strong>
                    {t(state === "empty" ? "No records yet" : "The preview is unavailable")}
                  </strong>
                  <p>
                    {t(
                      state === "empty"
                        ? "New entries appear here when the care team records them."
                        : "Reload the example to continue exploring.",
                    )}
                  </p>
                  {state === "error" && (
                    <button
                      className="land-button land-secondary"
                      onClick={() => setState("loading")}
                    >
                      {t("Retry preview")}
                    </button>
                  )}
                </div>
              ) : (
                <div className="land-swap" key={portal.id}>
                  <div className="land-preview-focus">
                    <div>
                      <strong>{t(portal.focus)}</strong>
                      <p>{t(portal.detail)}</p>
                    </div>
                    <span className="land-focus-icon">
                      <portal.icon size={32} weight="duotone" />
                    </span>
                  </div>
                  {portal.rows.map((row) => (
                    <div className="land-preview-row" key={row.label}>
                      <span className="land-tile">
                        <row.icon size={20} weight="duotone" />
                      </span>
                      <div>
                        <strong>{t(row.label)}</strong>
                        <small>{t(row.description)}</small>
                      </div>
                      <span className={`land-badge land-${row.tone}`}>{t(row.state)}</span>
                    </div>
                  ))}
                </div>
              )}
            </div>
            <div className="land-preview-caption">
              {t("Illustrative preview · Fictional records")}
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}

function Journey({
  language,
  onChange,
}: {
  language: Language;
  onChange: (language: Language) => void;
}) {
  const t = useText();
  const [step, setStep] = useState(0);
  const milestone = milestones[step]!;
  const sample = languages[language];
  return (
    <section className="land-section land-journey" id="chdr-growth" aria-labelledby="journey-title">
      <div className="land-frame">
        <header className="land-section-heading" data-land-reveal>
          <p className="land-kicker">{t("CHDR & growth")}</p>
          <h2 id="journey-title">{t("A record for every milestone.")}</h2>
          <p>
            {t(
              "The Child Health Development Record connects growth, vaccinations, screening and visits from birth to 60 months.",
            )}
          </p>
        </header>
        <div
          className="land-timeline"
          role="tablist"
          aria-label={t("Care journey milestones")}
          onKeyDown={(event) => tabKeys(event, step, milestones.length, setStep)}
        >
          {milestones.map((item, index) => (
            <button
              type="button"
              key={item.label}
              role="tab"
              id={`milestone-${index}`}
              aria-controls="milestone-details"
              aria-selected={step === index}
              tabIndex={step === index ? 0 : -1}
              onClick={() => setStep(index)}
            >
              <span>
                <item.icon size={23} weight="duotone" />
              </span>
              {t(item.label)}
            </button>
          ))}
        </div>
        <div className="land-journey-grid">
          <div className="land-journey-art">
            <Image
              src="/assets/landing-clinic.webp"
              alt={t(
                "A public health midwife reviewing a child health booklet together with a mother and baby.",
              )}
              width={1152}
              height={864}
              sizes="(max-width: 800px) 94vw, (max-width: 1344px) 50vw, 648px"
            />
          </div>
          <div className="land-journey-copy">
            <div
              id="milestone-details"
              role="tabpanel"
              aria-labelledby={`milestone-${step}`}
              tabIndex={0}
            >
              <div className="land-swap" key={step}>
                <h3>{t(milestone.title)}</h3>
                <p>{t(milestone.description)}</p>
              </div>
            </div>
            <div className="land-family-card">
              <div className="land-family-head">
                <span className="land-tile">
                  <BookOpenTextIcon size={22} weight="duotone" />
                </span>
                <p>{t("Family CHDR language preview")}</p>
              </div>
              <LanguageOptions language={language} onChange={onChange} />
              <div className="land-family-sample" lang={language} aria-live="polite">
                <strong>{sample.title}</strong>
                <p>{sample.description}</p>
                <div>
                  <span>{sample.entry}</span>
                  <span>{sample.detail}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
        <div className="land-chdr-features">
          {chdrCapabilities.map((item) => (
            <article key={item.title}>
              <span className="land-tile">
                <item.icon size={22} weight="duotone" />
              </span>
              <div>
                <h3>{t(item.title)}</h3>
                <p>{t(item.description)}</p>
              </div>
            </article>
          ))}
        </div>
        <div className="land-advisory">
          <ChartLineUpIcon size={25} weight="duotone" />
          <p>
            <strong>{t("Growth review flags are advisory.")}</strong>{" "}
            {t("A qualified clinician makes any diagnosis.")}
          </p>
        </div>
      </div>
    </section>
  );
}

function TrustAndFaq() {
  const t = useText();
  return (
    <>
      <section className="land-section land-trust" aria-labelledby="trust-title">
        <div className="land-frame">
          <header className="land-section-heading" data-land-reveal>
            <p className="land-kicker">{t("Privacy & governance")}</p>
            <h2 id="trust-title">{t("Shared care with clear access.")}</h2>
          </header>
          <div className="land-trust-grid">
            {trust.map((item) => (
              <article key={item.title}>
                <span className="land-tile">
                  <item.icon size={25} weight="duotone" />
                </span>
                <h3>{t(item.title)}</h3>
                <p>{t(item.description)}</p>
              </article>
            ))}
          </div>
        </div>
      </section>
      <section className="land-section land-faq" id="faq" aria-labelledby="faq-title">
        <div className="land-frame land-faq-grid">
          <header className="land-section-heading" data-land-reveal>
            <p className="land-kicker">{t("FAQ")}</p>
            <h2 id="faq-title">{t("Questions about getting started")}</h2>
          </header>
          <div className="land-questions">
            {questions.map(([question, answer]) => (
              <details key={question} name="land-faq">
                <summary>
                  {t(question)}
                  <PlusIcon size={20} />
                </summary>
                <p>{t(answer)}</p>
              </details>
            ))}
          </div>
        </div>
      </section>
    </>
  );
}

function Walkthrough({
  dialog,
  step,
  onStep,
}: {
  dialog: React.RefObject<HTMLDialogElement | null>;
  step: number;
  onStep: (step: number) => void;
}) {
  const t = useText();
  const current = walkthroughSteps[step]!;
  const last = step === walkthroughSteps.length - 1;
  return (
    <dialog
      className="land-walkthrough"
      ref={dialog}
      aria-labelledby="walkthrough-title"
      onClick={(event) => {
        if (event.target === event.currentTarget) dialog.current?.close();
      }}
    >
      <div className="land-walkthrough-inner">
        <div className="land-walkthrough-top">
          <h2 id="walkthrough-title">{t("Adhya walkthrough")}</h2>
          <button
            type="button"
            className="land-icon-button"
            aria-label={t("Close walkthrough")}
            onClick={() => dialog.current?.close()}
          >
            <XIcon size={22} />
          </button>
        </div>
        <div className="land-walkthrough-step land-swap" key={step} aria-live="polite">
          <span className="land-tile">
            <current.icon size={28} weight="duotone" />
          </span>
          <p className="land-kicker">
            {t("Step {current} of {total}")
              .replace("{current}", String(step + 1))
              .replace("{total}", String(walkthroughSteps.length))}
          </p>
          <h3>{t(current.title)}</h3>
          <p>{t(current.text)}</p>
        </div>
        <div className="land-walkthrough-actions">
          <button
            type="button"
            className="land-button land-secondary"
            disabled={step === 0}
            onClick={() => onStep(step - 1)}
          >
            <ArrowLeftIcon size={16} /> {t("Back")}
          </button>
          {last ? (
            <GetStarted />
          ) : (
            <button
              type="button"
              className="land-button land-primary"
              onClick={() => onStep(step + 1)}
            >
              {t("Next")} <ArrowRightIcon size={16} />
            </button>
          )}
        </div>
      </div>
    </dialog>
  );
}

export function Landing() {
  const [language, setLanguage] = useState<Language>("en");
  const [previewLanguage, setPreviewLanguage] = useState<Language>("en");
  const t = (message: string) => landingText(language, message);
  const [walkthroughStep, setWalkthroughStep] = useState(0);
  const page = useRef<HTMLDivElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const previous = document.documentElement.lang;
    document.documentElement.lang = language;
    return () => {
      document.documentElement.lang = previous;
    };
  }, [language]);

  useEffect(() => {
    if (
      !page.current ||
      !("IntersectionObserver" in window) ||
      window.matchMedia("(prefers-reduced-motion: reduce)").matches
    )
      return;
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue;
          entry.target.setAttribute("data-land-visible", "");
          observer.unobserve(entry.target);
        }
      },
      { threshold: 0.15 },
    );
    page.current
      .querySelectorAll("[data-land-reveal]")
      .forEach((element) => observer.observe(element));
    return () => observer.disconnect();
  }, []);

  function openWalkthrough() {
    setWalkthroughStep(0);
    dialog.current?.showModal();
  }

  return (
    <PageLanguage.Provider value={language}>
      <div ref={page} className="landing" lang={language}>
        <a className="land-skip" href="#overview">
          {t("Skip to content")}
        </a>
        <Header language={language} onChange={setLanguage} />
        <main>
          <Hero onWalkthrough={openWalkthrough} />
          <Portals />
          <Journey language={previewLanguage} onChange={setPreviewLanguage} />
          <TrustAndFaq />
        </main>
        <footer>
          <section className="land-frame land-footer-cta" aria-labelledby="get-started-title">
            <div>
              <h2 id="get-started-title">{t("Continue your care journey.")}</h2>
              <p>{t("Ask your clinic or platform administrator for an account.")}</p>
            </div>
            <GetStarted />
          </section>
          <div className="land-footer">
            <div className="land-frame land-footer-grid">
              <Brand />
              <nav aria-label={t("Footer navigation")}>
                {sections.map(([id, label]) => (
                  <a key={id} href={`#${id}`}>
                    {t(label)}
                  </a>
                ))}
              </nav>
              <p>{t("Family CHDR in English, Sinhala and Tamil")}</p>
            </div>
          </div>
        </footer>
        <Walkthrough dialog={dialog} step={walkthroughStep} onStep={setWalkthroughStep} />
      </div>
    </PageLanguage.Provider>
  );
}
