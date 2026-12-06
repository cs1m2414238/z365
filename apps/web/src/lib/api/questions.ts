import { z } from "zod";
import { api, parseResponse } from "./client";

export const questionTypes = [
  "COMPREHENSION",
  "CODING",
  "DEBUGGING",
  "TESTING",
  "ENGINEERING",
] as const;
export const questionStatuses = [
  "DRAFT",
  "VALIDATING",
  "VALIDATED",
  "IN_REVIEW",
  "PUBLISHED",
  "ARCHIVED",
] as const;
export const formats = ["SINGLE_CHOICE", "MULTI_CHOICE", "SHORT_TEXT"] as const;
const choice = z.object({ id: z.string(), text: z.string() });
const publicPrompt = z.object({
  id: z.string(),
  text: z.string(),
  format: z.enum(formats),
  choices: z.array(choice),
  weight: z.number(),
});
const test = z.object({
  id: z.string(),
  input: z.string(),
  expectedOutput: z.string(),
  visible: z.boolean(),
});
const failure = z.object({
  name: z.string(),
  answers: z.record(z.string(), z.array(z.string())),
  source: z.string(),
  language: z.string(),
  expectedVerdict: z.enum(["WRONG_ANSWER","RUNTIME_ERROR","TIME_LIMIT","MEMORY_LIMIT","OUTPUT_LIMIT","COMPILE_ERROR"]).default("WRONG_ANSWER"),
});
export const definitionSchema = z.object({
  type: z.enum(questionTypes),
  difficulty: z.enum(["EASY", "MEDIUM", "HARD"]),
  title: z.string(),
  statement: z.string(),
  topics: z.array(z.string()),
  languages: z.array(z.string()),
  starterCode: z.record(z.string(), z.string()),
  contextCode: z.string(),
  prompts: z.array(
    publicPrompt.extend({ acceptedAnswers: z.array(z.string()) }),
  ),
  tests: z.array(test),
  referenceSolutions: z.record(z.string(), z.string()),
  failureCases: z.array(failure),
  learnerExplanation: z.string(),
  timeLimitMs: z.number(),
  memoryLimitMb: z.number(),
  aiAssisted: z.boolean(),
});
export const publicQuestionSchema = definitionSchema
  .pick({
    type: true,
    difficulty: true,
    title: true,
    statement: true,
    topics: true,
    languages: true,
    starterCode: true,
    contextCode: true,
    timeLimitMs: true,
    memoryLimitMb: true,
  })
  .extend({
    id: z.string(),
    versionId: z.string(),
    version: z.number(),
    contentHash: z.string(),
    prompts: z.array(publicPrompt),
    examples: z.array(test.omit({ visible: true })),
    source: z.enum(["OFFICIAL", "COMMUNITY"]),
    authorName: z.string(),
    verified: z.boolean(),
    aiAssisted: z.boolean(),
  });
export const gradeSchema = z.object({
  verdict: z.string(),
  score: z.number().min(0).max(100),
  feedback: z.array(
    z.object({
      id: z.string(),
      passed: z.boolean(),
      earned: z.number(),
      possible: z.number(),
    }),
  ),
  explanation: z.string(),
  evaluatorVersion: z.string(),
  execution: z.record(z.string(), z.string()),
});
export const submissionSchema = z.object({
  id: z.string(),
  versionId: z.string(),
  state: z.enum(["EVALUATING", "COMPLETED", "ERROR"]),
  contentHash: z.string(),
  evaluatorVersion: z.string(),
  result: gradeSchema.nullable(),
  createdAt: z.string(),
});
export const versionSchema = z.object({
  id: z.string(),
  questionId: z.string(),
  number: z.number(),
  revision: z.number(),
  authorId: z.string(),
  source: z.enum(["OFFICIAL", "COMMUNITY"]),
  authorName: z.string(),
  verified: z.boolean(),
  status: z.enum(questionStatuses),
  contentHash: z.string(),
  definition: definitionSchema,
  validation: z
    .object({
      passed: z.boolean(),
      checks: z.array(z.string()),
      contentHash: z.string(),
      evaluatorVersion: z.string(),
      execution: z.record(z.string(), z.string()),
    })
    .nullable(),
  validatedHash: z.string().nullable(),
  reviewerId: z.string().nullable(),
  reviewNote: z.string().nullable(),
});
const accessSchema = z.object({
  author: z.boolean(),
  reviewer: z.boolean(),
  admin: z.boolean(),
  aiDrafting: z.boolean().default(false),
  curator: z.boolean().default(false),
});
export type QuestionDefinition = z.infer<typeof definitionSchema>;
export type PublicQuestion = z.infer<typeof publicQuestionSchema>;
export type QuestionVersion = z.infer<typeof versionSchema>;
export type Submission = z.infer<typeof submissionSchema>;
export type QuestionAnswer = {
  versionId: string;
  answers: Record<string, string[]>;
  source: string;
  language: string;
};

async function read<T>(
  url: string,
  schema: z.ZodType<T>,
  signal?: AbortSignal,
) {
  return parseResponse(schema, (await api.get(url, { signal })).data);
}
async function write<T>(
  method: "post" | "patch",
  url: string,
  input: unknown,
  schema: z.ZodType<T>,
  key?: string,
) {
  const csrf = await read(
    "/auth/csrf",
    z.object({ headerName: z.literal("X-CSRF-TOKEN"), token: z.string() }),
  );
  return parseResponse(
    schema,
    (
      await api.request({
        method,
        url,
        data: input,
        timeout: 120000,
        headers: {
          [csrf.headerName]: csrf.token,
          ...(key ? { "Idempotency-Key": key } : {}),
        },
      })
    ).data,
  );
}
export const questionApi = {
  list: (
    filters: {
      type?: string;
      difficulty?: string;
      source?: string;
      verified?: string;
      query?: string;
      topic?: string;
      page?: number;
    },
    signal?: AbortSignal,
  ) => {
    const params = new URLSearchParams(
      Object.entries(filters)
        .filter(([, value]) => value !== undefined && value !== "")
        .map(([key, value]) => [key, String(value)]),
    );
    return read(
      "/questions?" + params,
      z.object({
        items: z.array(publicQuestionSchema),
        total: z.number(),
        page: z.number(),
        size: z.number(),
      }),
      signal,
    );
  },
  detail: (id: string, signal?: AbortSignal) =>
    read("/questions/" + encodeURIComponent(id), publicQuestionSchema, signal),
  submit: (id: string, answer: QuestionAnswer, key: string) =>
    write(
      "post",
      "/questions/" + encodeURIComponent(id) + "/submissions",
      answer,
      submissionSchema,
      key,
    ),
  runSample: (id: string, sample: {
    versionId: string; exampleId: string; language: string; source: string;
  }) =>
    write("post", "/questions/" + encodeURIComponent(id) + "/sample-runs", sample,
      z.object({ verdict: z.string(), stdout: z.string().max(16384) })),
  result: (id: string, signal?: AbortSignal) =>
    read(
      "/question-submissions/" + encodeURIComponent(id),
      z.object({
        submission: submissionSchema,
        question: publicQuestionSchema,
      }),
      signal,
    ),
  history: (signal?: AbortSignal) =>
    read("/question-submissions", z.array(submissionSchema), signal),
  access: (signal?: AbortSignal) =>
    read("/studio/access", accessSchema, signal),
  studio: (signal?: AbortSignal) =>
    read("/studio/questions", z.array(versionSchema), signal),
  version: (id: string, signal?: AbortSignal) =>
    read("/studio/versions/" + encodeURIComponent(id), versionSchema, signal),
  create: (definition: QuestionDefinition, source = "COMMUNITY") =>
    write("post", "/studio/questions?source=" + source, definition, versionSchema),
  importCollection: () =>
    write("post", "/studio/official-collection/import", {}, z.object({collectionId:z.string(),imported:z.number(),alreadyImported:z.boolean()})),
  importCodingStarter: () =>
    write("post", "/studio/coding-starter/import", {}, z.object({collectionId:z.string(),imported:z.number(),alreadyImported:z.boolean()})),
  assist: (brief: string) =>
    write("post", "/studio/ai-drafts", { brief }, versionSchema),
  save: (version: QuestionVersion, definition: QuestionDefinition) =>
    write(
      "patch",
      "/studio/versions/" + version.id,
      { revision: version.revision, definition },
      versionSchema,
    ),
  action: (version: QuestionVersion, action: string, note = "") =>
    write(
      "post",
      "/studio/versions/" +
        version.id +
        (action === "fork"
          ? "/fork"
          : action === "validate"
            ? "/validate"
            : "/actions/" + action),
      { revision: version.revision, note },
      versionSchema,
    ),
  audit: (id: string) =>
    read(
      "/studio/versions/" + id + "/audit",
      z.array(
        z.object({
          actor_id: z.string(),
          action: z.string(),
          detail: z.string(),
          created_at: z.unknown(),
        }),
      ),
    ),
};
export function questionError(error: unknown) {
  const response = (
    error as { response?: { status?: number; data?: { message?: string } } }
  )?.response;
  if (response?.status === 401)
    return "Sign in to submit an answer or open Question Studio.";
  if (response?.status === 403)
    return "Your account does not have permission for this action.";
  return (
    response?.data?.message ||
    (error instanceof Error
      ? error.message
      : "Z365 could not complete this request.")
  );
}
export function newQuestion(
  type: QuestionDefinition["type"],
): QuestionDefinition {
  return {
    type,
    difficulty: "EASY",
    title: "Untitled question",
    statement: "",
    topics: [],
    languages: type === "COMPREHENSION" ? [] : ["python3"],
    starterCode: {},
    contextCode: "",
    prompts:
      type === "COMPREHENSION"
        ? [
            {
              id: "p1",
              text: "",
              format: "SINGLE_CHOICE",
              choices: [
                { id: "a", text: "" },
                { id: "b", text: "" },
              ],
              acceptedAnswers: [],
              weight: 1,
            },
          ]
        : [],
    tests: [],
    referenceSolutions: {},
    failureCases: [],
    learnerExplanation: "",
    timeLimitMs: 1000,
    memoryLimitMb: 128,
    aiAssisted: false,
  };
}
