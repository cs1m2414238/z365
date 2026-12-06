import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import MockAdapter from "axios-mock-adapter";
import {
  QuestionsPage,
  QuestionDetailPage,
  SubmissionResultPage,
} from "./questions-page";
import { QuestionStudio } from "./question-studio";
import { DashboardProvider } from "./dashboard-provider";
import { ThemeProvider } from "./theme-provider";
import { api } from "@/lib/api/client";
import { demoProfile } from "@/lib/api/demo";
vi.mock("@/components/code-editor", () => ({
  CodeEditor: ({
    value,
    label,
    onChange,
    readOnly,
  }: {
    value: string;
    label: string;
    onChange?: (value: string) => void;
    readOnly?: boolean;
  }) => (
    <textarea
      aria-label={label}
      value={value}
      readOnly={readOnly}
      onChange={(event) => onChange?.(event.target.value)}
    />
  ),
}));
let mock: MockAdapter;
const question = {
  id: "question-1",
  versionId: "version-1",
  version: 1,
  contentHash: "snapshot-hash",
  source: "COMMUNITY",
  authorName: "Test contributor",
  verified: false,
  aiAssisted: false,
  type: "COMPREHENSION",
  difficulty: "EASY",
  title: "Read a cache fallback",
  statement: "Read the expression and explain the fallback.",
  topics: ["Caching"],
  languages: [],
  starterCode: {},
  contextCode: "return cached ?? load();",
  prompts: [
    {
      id: "p1",
      text: "When is load called?",
      format: "SINGLE_CHOICE",
      choices: [
        { id: "missing", text: "When the cached value is missing" },
        { id: "always", text: "Always" },
      ],
      weight: 1,
    },
  ],
  examples: [],
  timeLimitMs: 1000,
  memoryLimitMb: 128,
};
const submission = {
  id: "submission-1",
  versionId: "version-1",
  state: "COMPLETED",
  contentHash: "snapshot-hash",
  evaluatorVersion: "comprehension-exact-v1",
  createdAt: "2026-11-07T06:00:00Z",
  result: {
    verdict: "WRONG_ANSWER",
    score: 40,
    feedback: [{ id: "p1", passed: false, earned: 0, possible: 1 }],
    explanation: "Backend-authored explanation.",
    evaluatorVersion: "comprehension-exact-v1",
    execution: {},
  },
};
beforeEach(() => {
  localStorage.clear();
  mock = new MockAdapter(api, { onNoMatch: "throwException" });
  mock
    .onGet("/users/me")
    .reply(200, {
      success: true,
      data: { ...demoProfile, id: "learner", displayName: "Learner", avatarUrl: null },
    });
  mock
    .onGet("/studio/access")
    .reply(200, {
      success: true,
      data: { author: false, reviewer: false, admin: false, aiDrafting: false },
    });
  mock
    .onGet("/auth/csrf")
    .reply(200, {
      success: true,
      data: { headerName: "X-CSRF-TOKEN", token: "test-only-csrf" },
    });
  mock
    .onGet("/questions/question-1")
    .reply(200, { success: true, data: question });
  mock
    .onGet("/question-submissions/submission-1")
    .reply(200, { success: true, data: { submission, question } });
});
afterEach(() => {
  mock.restore();
  cleanup();
});
function mount(entry: string) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <ThemeProvider>
          <DashboardProvider>
            <Routes>
              <Route path="/questions" element={<QuestionsPage />} />
              <Route path="/questions/:id" element={<QuestionDetailPage />} />
              <Route
                path="/submissions/:id"
                element={<SubmissionResultPage />}
              />
              <Route path="/studio/questions" element={<QuestionStudio />} />
            </Routes>
          </DashboardProvider>
        </ThemeProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}
describe("backend-connected questions", () => {
  it("filters published questions with the API and never falls back to sample questions", async () => {
    mock
      .onGet(/\/questions\?/)
      .reply((config) => [
        200,
        {
          success: true,
          data: {
            items: config.url?.includes("type=DEBUGGING") ? [] : [question],
            total: config.url?.includes("type=DEBUGGING") ? 0 : 1,
            page: 0,
            size: 20,
          },
        },
      ]);
    mount("/questions");
    await screen.findByRole("heading", { name: "Read a cache fallback" });
    fireEvent.change(screen.getByLabelText("Question type"), {
      target: { value: "DEBUGGING" },
    });
    await screen.findByRole("heading", { name: "No published questions yet" });
    expect(
      mock.history.get.some((request) =>
        request.url?.includes("type=DEBUGGING"),
      ),
    ).toBe(true);
    expect(screen.queryByText("Two Sum")).toBeNull();
  });
  it("sends the version, CSRF token and idempotency key and displays the backend grade", async () => {
    mock
      .onPost("/questions/question-1/submissions")
      .reply(201, { success: true, data: submission });
    mount("/questions/question-1");
    await screen.findByRole("radio", {
      name: "When the cached value is missing",
    });
    await waitFor(() =>
      expect(
        screen.getByRole("button", { name: "Submit answer" }),
      ).toBeTruthy(),
    );
    fireEvent.click(
      screen.getByRole("radio", { name: "When the cached value is missing" }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Submit answer" }));
    await screen.findByRole("heading", { name: "WRONG ANSWER" });
    expect(screen.getByText("40")).toBeTruthy();
    expect(screen.getByText("Backend-authored explanation.")).toBeTruthy();
    const request = mock.history.post[0];
    expect(JSON.parse(request.data)).toMatchObject({
      versionId: "version-1",
      answers: { p1: ["missing"] },
    });
    expect(request.headers?.["X-CSRF-TOKEN"]).toBe("test-only-csrf");
    expect(request.headers?.["Idempotency-Key"]).toBeTruthy();
    expect(mock.history.post).toHaveLength(1);
  });
  it("does not render a fabricated grade when evaluation infrastructure fails", async () => {
    mock
      .onGet("/question-submissions/submission-1")
      .reply(200, {
        success: true,
        data: {
          submission: { ...submission, state: "ERROR", result: null },
          question,
        },
      });
    mount("/submissions/submission-1");
    await screen.findByRole("heading", {
      name: "Evaluation could not complete",
    });
    expect(screen.getByText(/No grade was assigned/)).toBeTruthy();
    expect(screen.queryByText("40")).toBeNull();
  });
  it("keeps the studio answer key behind backend access checks", async () => {
    mount("/studio/questions");
    await screen.findByRole("heading", { name: "Question Studio" });
    expect(
      screen.getByText(/Sign in to contribute questions/),
    ).toBeTruthy();
    expect(screen.queryByLabelText("Private reference solution")).toBeNull();
    expect(
      mock.history.get.some((request) => request.url === "/studio/questions"),
    ).toBe(false);
  });
  it("sends source and Verified filters to the shared question API", async()=>{
    mock.onGet(/\/questions\?/).reply(200,{success:true,data:{items:[{...question,source:"OFFICIAL",aiAssisted:true,verified:true}],total:1,page:0,size:20}});
    mount("/questions");
    await screen.findByRole("heading",{name:question.title});
    expect(screen.getByText("Z365 Official",{selector:"span"})).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Question source"),{target:{value:"AI_ASSISTED"}});
    fireEvent.click(screen.getByLabelText("Verified only"));
    await waitFor(()=>expect(mock.history.get.some(request=>request.url?.includes("source=AI_ASSISTED") && request.url?.includes("verified=true"))).toBe(true));
  });
});
