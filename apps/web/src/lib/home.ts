import { resources, type Resource } from "@/lib/data";

export const homeTracks = [
  { id: "all", label: "For you" },
  { id: "learn", label: "Learn" },
  { id: "practice", label: "Practice" },
  { id: "projects", label: "Build" },
  { id: "labs", label: "Debug" },
  { id: "agents", label: "Agents" },
] as const;
export type HomeTrack = (typeof homeTracks)[number]["id"];

export const homeSectionLabels: Record<Resource["section"], string> = {
  learn: "Learning path",
  practice: "Coding practice",
  projects: "Project blueprint",
  labs: "Debugging lab",
  agents: "Agent concept",
};

const featuredIds = ["react", "lru-cache", "chat-app", "race-lab"];
export function homeResources(track: HomeTrack) {
  return track === "all"
    ? featuredIds.flatMap((id) =>
        resources.filter((resource) => resource.id === id),
      )
    : resources.filter((resource) => resource.section === track);
}

export const sessionPlan = [
  {
    id: "learn",
    title: "Explore a React pattern",
    resource: "react",
    section: "learn",
    detail: "Understand one new concept",
  },
  {
    id: "practice",
    title: "Think through an LRU cache",
    resource: "lru-cache",
    section: "practice",
    detail: "Put your reasoning to work",
  },
  {
    id: "build",
    title: "Plan your next project",
    resource: "task-manager",
    section: "projects",
    detail: "Turn an idea into a small step",
  },
] as const;
export const HOME_PLAN_STORAGE_KEY = "z365.home-plan.v1";

export function readSessionPlan(raw: string | null): string[] {
  try {
    const value: unknown = JSON.parse(raw || "[]");
    return Array.isArray(value)
      ? [
          ...new Set(
            value.filter(
              (id): id is string =>
                typeof id === "string" &&
                sessionPlan.some((item) => item.id === id),
            ),
          ),
        ]
      : [];
  } catch {
    return [];
  }
}
