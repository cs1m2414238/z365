import { useState } from "react";
import {
  ArrowDown,
  ArrowRight,
  ArrowUpRight,
  Check,
  CheckCheck,
  RotateCcw,
} from "lucide-react";
import Link from "@/components/ui/link";
import { Z365Icon, type Z365IconName } from "@/components/ui/z365-icon";
import { Button } from "@/components/ui/button";
import { progressStorageKey, useDashboard } from "@/lib/dashboard-context";
import {
  homeResources,
  homeSectionLabels,
  homeTracks,
  HOME_PLAN_STORAGE_KEY,
  sessionPlan,
  type HomeTrack,
} from "@/lib/home";
import { useHomePlan } from "@/lib/use-home-plan";
import type { Resource } from "@/lib/data";

function HomeResource({ resource }: { resource: Resource }) {
  const href = `/${resource.section}?resource=${resource.id}`;
  return (
    <article className="home-resource glass" data-section={resource.section}>
      <div className="home-resource-top">
        <span className="home-path-icon">
          <Z365Icon name={resource.section} size={22} />
        </span>
        <span className="home-resource-type">
          {homeSectionLabels[resource.section]}
        </span>
        <ArrowUpRight size={15} aria-hidden="true" />
      </div>
      <h3>
        <Link href={href}>{resource.title}</Link>
      </h3>
      <p>{resource.description}</p>
      <span className="home-resource-meta">
        {resource.meta.replace(/\s*·\s*\d+ points$/, "")}
      </span>
      <Link
        className="home-resource-action"
        href={href}
        aria-label={`Explore ${resource.title}`}
      >
        Explore <ArrowRight size={14} />
      </Link>
    </article>
  );
}

export function HomePage() {
  const dashboard = useDashboard();
  const storageKey = progressStorageKey(HOME_PLAN_STORAGE_KEY, dashboard);
  return <HomeContent key={storageKey} storageKey={storageKey} />;
}

function HomeContent({ storageKey }: { storageKey: string | null }) {
  const dashboard = useDashboard();
  const [track, setTrack] = useState<HomeTrack>("all");
  const plan = useHomePlan(storageKey);
  const completed = plan.completed.length;
  const firstName =
    dashboard.source === "api" && dashboard.identity.isSuccess
      ? dashboard.profile.name.trim().split(/\s+/)[0]
      : undefined;
  const profileHref =
    dashboard.source === "demo" ? "/?source=demo" : "/?source=api";
  return (
    <div className="home-page">
      <div className="home-heading">
        <div>
          <h1>
            {firstName
              ? `Make it a good one, ${firstName}.`
              : "Make today a building day."}
          </h1>
        </div>
        <span className="home-preview-label">
          <i /> Explore the preview
        </span>
      </div>

      <section className="home-hero glass" aria-labelledby="home-hero-title">
        <div className="home-hero-copy">
          <span className="home-overline">A LITTLE BETTER, EVERY DAY</span>
          <h2 id="home-hero-title">
            Small steps.
            <br />
            <em>Real engineering.</em>
          </h2>
          <p>
            Learn a concept. Put it into practice. Build something that makes it
            yours.
          </p>
          <div className="home-hero-actions">
            <Button asChild>
              <Link href="/questions">
                Find your next challenge <ArrowRight size={15} />
              </Link>
            </Button>
            <a className="home-text-link" href="#home-explore">
              Explore your paths <ArrowDown size={14} />
            </a>
          </div>
        </div>
        <div className="home-journey" aria-label="Your engineering journey">
          {[
            {
              number: "01",
              icon: "learn",
              title: "Understand the why",
              text: "Make the fundamentals click.",
              href: "/learn",
            },
            {
              number: "02",
              icon: "practice",
              title: "Work through the how",
              text: "Give your thinking a challenge.",
              href: "/practice",
            },
            {
              number: "03",
              icon: "projects",
              title: "Make something real",
              text: "Turn your skills into software.",
              href: "/projects",
            },
          ].map((item) => (
            <Link
              className="home-journey-step"
              data-section={item.icon}
              href={item.href}
              key={item.number}
            >
              <span className="home-path-icon">
                <Z365Icon name={item.icon as Z365IconName} size={22} />
              </span>
              <span>
                <strong>{item.title}</strong>
                <small>{item.text}</small>
              </span>
              <span className="home-step-number">{item.number}</span>
              <ArrowUpRight className="home-step-arrow" size={15} />
            </Link>
          ))}
        </div>
        <div className="home-stacks">
          <span>YOUR STACK, YOUR WAY</span>
          <span>
            React <i>/</i> Next.js
          </span>
          <span>
            Java <i>/</i> Spring
          </span>
          <span>
            Python <i>/</i> FastAPI
          </span>
          <span>
            Node.js <i>/</i> Express
          </span>
        </div>
      </section>

      <div className="home-content-grid">
        <section
          className="home-explore"
          id="home-explore"
          aria-labelledby="home-explore-title"
        >
          <div className="home-section-heading">
            <div>
              <h2 id="home-explore-title">Find your next step</h2>
              <p>Follow your curiosity. Pick a path to explore.</p>
            </div>
            <Link
              className="home-text-link"
              href={track === "all" ? "/learn" : `/${track}`}
            >
              View all <ArrowRight size={14} />
            </Link>
          </div>
          <div
            className="home-track-tabs"
            role="group"
            aria-label="Explore by focus"
          >
            {homeTracks.map((item) => (
              <button
                key={item.id}
                type="button"
                aria-pressed={track === item.id}
                onClick={() => setTrack(item.id)}
              >
                {item.label}
              </button>
            ))}
          </div>
          <div
            className="home-resource-grid"
            aria-live="polite"
            aria-atomic="false"
          >
            {homeResources(track).map((resource) => (
              <HomeResource key={resource.id} resource={resource} />
            ))}
          </div>
          <p className="home-preview-note">
            Sample paths to explore. Verified activity stays on your coding
            profile.
          </p>
        </section>

        <aside className="home-companion" aria-label="Your session and profile">
          <section
            className="home-session glass"
            aria-labelledby="home-session-title"
          >
            <div className="home-section-heading">
              <div>
                <span className="home-overline">ONE THING AT A TIME</span>
                <h2 id="home-session-title">Your session plan</h2>
              </div>
              <span className="home-session-icon">
                <CheckCheck size={19} />
              </span>
            </div>
            <div className="home-plan-summary">
              <div className="home-plan-ring" aria-hidden="true">
                <svg viewBox="0 0 64 64">
                  <circle cx="32" cy="32" r="27" />
                  <circle
                    cx="32"
                    cy="32"
                    r="27"
                    pathLength="100"
                    strokeDasharray={`${(completed / sessionPlan.length) * 100} 100`}
                  />
                </svg>
                <span>
                  {completed}
                  <small>/{sessionPlan.length}</small>
                </span>
              </div>
              <div>
                <strong>
                  {completed === sessionPlan.length
                    ? "A little further forward."
                    : completed
                      ? "Keep that momentum."
                      : "Start small. Make it count."}
                </strong>
                <p>
                  {completed} of {sessionPlan.length} steps checked off
                </p>
              </div>
            </div>
            <ul className="home-plan-list">
              {sessionPlan.map((item) => {
                const checked = plan.completed.includes(item.id);
                return (
                  <li key={item.id} data-checked={checked}>
                    <label className="home-plan-check">
                      <input
                        type="checkbox"
                        checked={checked}
                        disabled={!storageKey}
                        onChange={() => plan.toggle(item.id)}
                        aria-label={`Mark ${item.title} complete`}
                      />
                      <span aria-hidden="true">
                        {checked && <Check size={12} />}
                      </span>
                    </label>
                    <div>
                      <Link href={`/${item.section}?resource=${item.resource}`}>
                        {item.title}
                      </Link>
                      <span>{item.detail}</span>
                    </div>
                  </li>
                );
              })}
            </ul>
            <div className="home-plan-footer">
              <span>
                {!storageKey ? "Sign in to save progress" : plan.persistent
                  ? "Saved in this browser"
                  : "Kept for this session"}
              </span>
              <button
                type="button"
                onClick={plan.reset}
                disabled={!completed}
                aria-label="Reset session plan"
              >
                <RotateCcw size={12} /> Reset
              </button>
            </div>
            <span className="sr-only" role="status">
              {completed} of {sessionPlan.length} session steps checked off.
            </span>
          </section>

          <section
            className="home-profile-card glass"
            aria-labelledby="home-profile-title"
          >
            <span className="home-profile-glyph" aria-hidden="true">
              <Z365Icon name="profile" size={36} />
            </span>
            <h2 id="home-profile-title">
              Your progress
              <br /> has a home.
            </h2>
            <p>
              Your identity, coding activity, and connected platforms. All in
              one place.
            </p>
            <Link className="home-text-link" href={profileHref}>
              Open your coding profile <ArrowUpRight size={15} />
            </Link>
          </section>
        </aside>
      </div>
    </div>
  );
}

