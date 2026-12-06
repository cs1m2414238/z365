import { lazy, Suspense, useRef, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { useNavigate, useParams, useSearchParams } from "react-router-dom";
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  Search,
  ShieldCheck,
} from "lucide-react";
import Link from "@/components/ui/link";
import { Button } from "@/components/ui/button";
import { Z365Icon } from "@/components/ui/z365-icon";
import { useDashboard } from "@/lib/dashboard-context";
import {
  questionApi,
  questionError,
  questionTypes,
  type PublicQuestion,
  type QuestionAnswer,
} from "@/lib/api/questions";
const CodeEditor = lazy(() =>
  import("@/components/code-editor").then((module) => ({
    default: module.CodeEditor,
  })),
);
function Code(props: React.ComponentProps<typeof CodeEditor>) {
  return (
    <Suspense
      fallback={<pre className="question-code-fallback">{props.value}</pre>}
    >
      <CodeEditor {...props} />
    </Suspense>
  );
}

export function QuestionsPage() {
  const [params, setParams] = useSearchParams();
  const filters = {
    query: params.get("query") || "",
    type: params.get("type") || "",
    difficulty: params.get("difficulty") || "",
    topic: params.get("topic") || "",
    source: params.get("origin") || "",
    verified: params.get("verified") || "",
    page: Number(params.get("page") || 0),
  };
  const [search, setSearch] = useState(filters.query);
  const questions = useQuery({
    queryKey: ["questions", filters],
    queryFn: ({ signal }) => questionApi.list(filters, signal),
  });
  const dashboard = useDashboard();
  const access = useQuery({
    queryKey: ["studio-access", dashboard.record?.id],
    queryFn: ({ signal }) => questionApi.access(signal),
    enabled: dashboard.source === "api" && dashboard.identity.isSuccess,
    retry: false,
  });
  function filter(key: string, value: string) {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    next.delete("page");
    setParams(next);
  }
  return (
    <div className="question-page">
      <header className="question-page-heading">
        <div>
          <span className="question-overline">
            THINK IT THROUGH. MAKE IT WORK.
          </span>
          <h1>
            Problem explorer<span>.</span>
          </h1>
          <p>
            Read, reason, build, and debug. Every answer is evaluated by Z365.
          </p>
        </div>
        <div className="question-actions">
          <Link className="button button-secondary" href="/submissions">
            Your submissions
          </Link>
          {access.data?.author && (
            <Link className="button button-primary" href="/studio/questions">
              Contribute a question <ArrowRight size={15} />
            </Link>
          )}
        </div>
      </header>
      <form
        className="question-filters glass"
        onSubmit={(event) => {
          event.preventDefault();
          filter("query", search);
        }}
      >
        <label className="question-search">
          <Search size={16} />
          <span className="sr-only">Search questions</span>
          <input
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Search questions…"
          />
        </label>
        <label>
          <span className="sr-only">Question type</span>
          <select
            aria-label="Question type"
            value={filters.type}
            onChange={(event) => filter("type", event.target.value)}
          >
            <option value="">All types</option>
            {questionTypes.map((type) => (
              <option key={type}>{type}</option>
            ))}
          </select>
        </label>
        <label>
          <span className="sr-only">Difficulty</span>
          <select
            aria-label="Difficulty"
            value={filters.difficulty}
            onChange={(event) => filter("difficulty", event.target.value)}
          >
            <option value="">All difficulties</option>
            {["EASY", "MEDIUM", "HARD"].map((value) => (
              <option key={value}>{value}</option>
            ))}
          </select>
        </label>
        <input
          aria-label="Topic filter"
          value={filters.topic}
          placeholder="Topic"
          onChange={(event) => filter("topic", event.target.value)}
        />
        <select aria-label="Question source" value={filters.source} onChange={(event)=>filter("origin",event.target.value)}>
          <option value="">All sources</option>
          <option value="OFFICIAL">Z365 Official</option>
          <option value="COMMUNITY">Community</option>
          <option value="AI_ASSISTED">AI-assisted</option>
        </select>
        <label className="question-verified-filter"><input type="checkbox" checked={filters.verified==="true"} onChange={(event)=>filter("verified",event.target.checked?"true":"")} />Verified only</label>
        <Button type="submit" size="sm">
          Search
        </Button>
      </form>
      {questions.isPending ? (
        <p role="status" className="question-empty glass">
          Loading published questions…
        </p>
      ) : questions.isError ? (
        <p role="alert" className="question-alert">
          {questionError(questions.error)}
        </p>
      ) : (
        <>
          <div className="question-results-heading">
            <strong>{questions.data.total} published questions</strong>
            <span>Versioned. Validated. Reviewed.</span>
          </div>
          <div className="question-list">
            {questions.data.items.map((question) => (
              <Link
                className="question-list-item glass"
                href={"/questions/" + question.id}
                key={question.versionId}
              >
                <span className="question-type-icon">
                  <Z365Icon
                    name={question.type === "DEBUGGING" ? "labs" : "practice"}
                    size={22}
                  />
                </span>
                <div>
                  <div className="question-list-meta">
                    <span>{question.type}</span>
                    <span
                      className={
                        "question-difficulty " +
                        question.difficulty.toLowerCase()
                      }
                    >
                      {question.difficulty}
                    </span>
                    <span>v{question.version}</span>
                    <span>{question.source === "OFFICIAL" ? "Z365 Official" : "Community"}</span>
                    {question.aiAssisted && <span>AI-assisted</span>}
                    {question.verified && <span className="question-verified"><ShieldCheck size={11} /> Verified</span>}
                  </div>
                  <h2>{question.title}</h2>
                  <p className="question-attribution">By {question.authorName}</p>
                  <div className="question-topics">
                    {question.topics.map((topic) => (
                      <span key={topic}>{topic}</span>
                    ))}
                  </div>
                </div>
                <ArrowRight size={17} />
              </Link>
            ))}
          </div>
          {!questions.data.items.length && (
            <section className="question-empty glass">
              <Z365Icon name="learn" size={32} />
              <h2>No published questions yet</h2>
              <p>
                {Object.values(filters).some(Boolean)
                  ? "Try another filter. Only approved, published versions appear here."
                  : "Questions appear here after reference validation and independent review."}
              </p>
              <Link className="question-inline-link" href="/studio/questions">
                Open Question Studio <ArrowRight size={14} />
              </Link>
            </section>
          )}
          <div className="question-pagination">
            <button
              disabled={filters.page === 0}
              onClick={() => {
                const next = new URLSearchParams(params);
                next.set("page", String(filters.page - 1));
                setParams(next);
              }}
            >
              Previous
            </button>
            <span>Page {filters.page + 1}</span>
            <button
              disabled={
                (filters.page + 1) * questions.data.size >= questions.data.total
              }
              onClick={() => {
                const next = new URLSearchParams(params);
                next.set("page", String(filters.page + 1));
                setParams(next);
              }}
            >
              Next
            </button>
          </div>
        </>
      )}
    </div>
  );
}

export function QuestionDetailPage() {
  const { id = "" } = useParams();
  const question = useQuery({
    queryKey: ["question", id],
    queryFn: ({ signal }) => questionApi.detail(id, signal),
  });
  if (question.isPending)
    return (
      <p role="status" className="question-empty glass">
        Loading the question…
      </p>
    );
  if (question.isError)
    return (
      <p role="alert" className="question-alert">
        {questionError(question.error)}
      </p>
    );
  return (
    <QuestionSubmission
      key={question.data.versionId}
      question={question.data}
    />
  );
}
function QuestionSubmission({ question }: { question: PublicQuestion }) {
  const navigate = useNavigate();
  const dashboard = useDashboard();
  const [answers, setAnswers] = useState<Record<string, string[]>>({});
  const [language, setLanguage] = useState(question.languages[0] || "python3");
  const [source, setSource] = useState(question.starterCode[language] || "");
  const requestKey = useRef(crypto.randomUUID() as string);
  const [exampleId, setExampleId] = useState(question.examples[0]?.id ?? "");
  const sample = useMutation({
    mutationFn: () => questionApi.runSample(question.id, {
      versionId: question.versionId, exampleId, language, source,
    }),
  });
  const submission = useMutation({
    mutationFn: () =>
      questionApi.submit(
        question.id,
        { versionId: question.versionId, answers, language, source },
        requestKey.current,
      ),
    onSuccess: (result) => navigate("/submissions/" + result.id),
  });
  function update(id: string, next: string[]) {
    setAnswers((current) => ({ ...current, [id]: next }));
    requestKey.current = crypto.randomUUID();
  }
  return (
    <div className="question-page">
      <Link className="question-back" href="/questions">
        <ArrowLeft size={14} /> Question bank
      </Link>
      <header className="question-page-heading">
        <div>
          <div className="question-list-meta">
            <span>{question.type}</span>
            <span
              className={
                "question-difficulty " + question.difficulty.toLowerCase()
              }
            >
              {question.difficulty}
            </span>
            <span>Version {question.version}</span>
            <span>{question.source === "OFFICIAL" ? "Z365 Official" : "Community"}</span>
            {question.aiAssisted && <span>AI-assisted</span>}
          </div>
          <h1>{question.title}</h1>
          <p>By {question.authorName}</p>
          <div className="question-topics">
            {question.topics.map((topic) => (
              <span key={topic}>{topic}</span>
            ))}
          </div>
        </div>
        <span className="question-verified">
          <ShieldCheck size={15} /> {question.verified ? "Verified" : "Validated & reviewed"}
        </span>
      </header>
      <div className="question-solving-grid">
        <section className="question-statement glass">
          <h2>The question</h2>
          <p>{question.statement}</p>
          {question.contextCode && (
            <Code
              value={question.contextCode}
              language={question.languages[0] || "javascript"}
              readOnly
              label="Question context code"
              height={240}
            />
          )}
          {question.examples.map((example, index) => (
            <div className="question-example" key={example.id}>
              <h3>Example {index + 1}</h3>
              <span>Input</span>
              <pre>{example.input || "(empty)"}</pre>
              <span>Output</span>
              <pre>{example.expectedOutput}</pre>
            </div>
          ))}
          {question.type !== "COMPREHENSION" && (
            <p className="question-muted">
              Read stdin and write the answer to stdout. Hidden checks run in an
              isolated environment. Limit: {question.timeLimitMs} ms ·{" "}
              {question.memoryLimitMb} MB.
            </p>
          )}
        </section>
        <form
          className="question-answer-panel glass"
          onSubmit={(event) => {
            event.preventDefault();
            submission.mutate();
          }}
          aria-busy={submission.isPending}
        >
          <h2>Your answer</h2>
          {question.type === "COMPREHENSION" ? (
            question.prompts.map((prompt, index) => (
              <fieldset key={prompt.id} className="question-prompt">
                <legend>
                  <span>{String(index + 1).padStart(2, "0")}</span>
                  {prompt.text}
                </legend>
                {prompt.format === "SHORT_TEXT" ? (
                  <>
                    <input
                      aria-label={prompt.text}
                      value={answers[prompt.id]?.[0] || ""}
                      maxLength={2000}
                      onChange={(event) =>
                        update(prompt.id, [event.target.value])
                      }
                    />
                    <small>
                      Exact accepted terms are checked after normalizing case
                      and whitespace.
                    </small>
                  </>
                ) : (
                  prompt.choices.map((choice) => (
                    <label className="question-answer-choice" key={choice.id}>
                      <input
                        type={
                          prompt.format === "SINGLE_CHOICE"
                            ? "radio"
                            : "checkbox"
                        }
                        name={prompt.id}
                        checked={(answers[prompt.id] || []).includes(choice.id)}
                        onChange={(event) =>
                          update(
                            prompt.id,
                            prompt.format === "SINGLE_CHOICE"
                              ? [choice.id]
                              : event.target.checked
                                ? [...(answers[prompt.id] || []), choice.id]
                                : (answers[prompt.id] || []).filter(
                                    (value) => value !== choice.id,
                                  ),
                          )
                        }
                      />
                      <span>{choice.text}</span>
                    </label>
                  ))
                )}
              </fieldset>
            ))
          ) : (
            <>
              <label className="question-field">
                Language
                <select
                  value={language}
                  onChange={(event) => {
                    setLanguage(event.target.value);
                    setSource(question.starterCode[event.target.value] || "");
                    requestKey.current = crypto.randomUUID();
                  }}
                >
                  {question.languages.map((value) => (
                    <option key={value}>{value}</option>
                  ))}
                </select>
              </label>
              <Code
                value={source}
                language={language}
                label="Your solution code"
                height={430}
                onChange={(value) => {
                  setSource(value);
                  requestKey.current = crypto.randomUUID();
                }}
              />
            </>
          )}
          {submission.isError && (
            <p role="alert" className="question-alert">
              {questionError(submission.error)}
            </p>
          )}
          {(question.type === "CODING" || question.type === "DEBUGGING") &&
            question.examples.length > 0 && dashboard.source === "api" && dashboard.identity.isSuccess && (
              <div className="question-example">
                <label>
                  Public example{" "}
                  <select value={exampleId} disabled={sample.isPending} onChange={(event) => {
                    setExampleId(event.target.value);
                    sample.reset();
                  }}>
                    {question.examples.map((example, index) => (
                      <option key={example.id} value={example.id}>Example {index + 1}</option>
                    ))}
                  </select>
                </label>
                <Button type="button" variant="secondary" disabled={sample.isPending || submission.isPending || !source.trim()}
                  onClick={() => sample.mutate()}>
                  {sample.isPending ? "Running…" : "Run sample"}
                </Button>
                {sample.isError && <p role="alert" className="question-alert">{questionError(sample.error)}</p>}
                {sample.data && <div role="status">
                  <p>{sample.data.verdict === "OK" ? "Program finished" : sample.data.verdict.replaceAll("_", " ")}</p>
                  <pre>{sample.data.stdout || "(no output)"}</pre>
                </div>}
              </div>
            )}
          <div className="question-submit-footer">
            <span>Evaluated against question version {question.version}.</span>
            {dashboard.source === "api" && dashboard.identity.isSuccess ? (
              <Button type="submit" disabled={submission.isPending || sample.isPending}>
                {submission.isPending ? "Evaluating…" : "Submit answer"}
                <ArrowRight size={15} />
              </Button>
            ) : (
              <Link
                className="button button-primary"
                href={
                  "/login?redirect=" +
                  encodeURIComponent("/questions/" + question.id)
                }
              >
                Sign in to submit <ArrowRight size={15} />
              </Link>
            )}
          </div>
        </form>
      </div>
    </div>
  );
}

export function SubmissionResultPage() {
  const { id = "" } = useParams();
  const dashboard = useDashboard();
  const account = dashboard.source === "api" && dashboard.identity.isSuccess ? dashboard.record?.id : undefined;
  const result = useQuery({
    queryKey: ["question-result", account, id],
    queryFn: ({ signal }) => questionApi.result(id, signal),
    retry: false,
    enabled: !!account,
    refetchInterval: (query) =>
      query.state.data?.submission.state === "EVALUATING" ? 1500 : false,
  });
  if (!account && !dashboard.identity.isPending) return <section className="question-empty glass"><h1>Your evaluation is private.</h1><p>Sign in to the account that submitted this answer.</p><Link className="button button-primary" href={"/login?redirect="+encodeURIComponent("/submissions/"+id)}>Sign in to view your result</Link></section>;
  if (result.isPending)
    return (
      <p role="status" className="question-empty glass">
        Loading your evaluation…
      </p>
    );
  if (result.isError)
    return (
      <p role="alert" className="question-alert">
        {questionError(result.error)}
      </p>
    );
  const { submission, question } = result.data;
  return (
    <div className="question-page">
      <Link className="question-back" href="/submissions">
        <ArrowLeft size={14} /> Your submissions
      </Link>
      <header className="question-page-heading">
        <div>
          <span className="question-overline">YOUR SUBMISSION</span>
          <h1>{question.title}</h1>
          <p>
            Question version {question.version} ·{" "}
            {new Date(submission.createdAt).toLocaleString()}
          </p>
        </div>
      </header>
      <section className="question-result glass" aria-live="polite">
        {submission.state === "EVALUATING" ? (
          <>
            <h2>Evaluation in progress</h2>
            <p>
              Waiting for the backend evaluation. No result has been assigned.
            </p>
          </>
        ) : submission.state === "ERROR" ? (
          <>
            <h2>Evaluation could not complete</h2>
            <p>
              No grade was assigned. The execution service may be unavailable or
              the answer format was invalid.
            </p>
          </>
        ) : (
          submission.result && (
            <>
              <div
                className={
                  "question-verdict " +
                  (submission.result.verdict === "ACCEPTED" ? "accepted" : "")
                }
              >
                <CheckCircle2 size={23} />
                <h2>{submission.result.verdict.replaceAll("_", " ")}</h2>
                <strong>
                  {submission.result.score}
                  <small>/100</small>
                </strong>
              </div>
              <div className="question-feedback">
                {submission.result.feedback.map((item) => (
                  <div key={item.id}>
                    <span>
                      {question.prompts.find((prompt) => prompt.id === item.id)
                        ?.text || "Example " + item.id}
                    </span>
                    <strong>
                      {item.passed ? "Passed" : "Needs another look"} ·{" "}
                      {item.earned}/{item.possible}
                    </strong>
                  </div>
                ))}
              </div>
              <h3>Explanation</h3>
              <p>{submission.result.explanation}</p>
            </>
          )
        )}
        <div className="question-provenance">
          <span>Evaluator: {submission.evaluatorVersion}</span>
          <span>Version ID: {submission.versionId}</span>
          <span>Content fingerprint: {submission.contentHash}</span>
        </div>
        <Link
          className="button button-secondary"
          href={"/questions/" + question.id}
        >
          Back to question <ArrowRight size={14} />
        </Link>
      </section>
    </div>
  );
}
export function SubmissionHistoryPage() {
  const dashboard = useDashboard();
  const account = dashboard.source === "api" && dashboard.identity.isSuccess ? dashboard.record?.id : undefined;
  const history = useQuery({
    queryKey: ["question-history", account],
    queryFn: ({ signal }) => questionApi.history(signal),
    retry: false,
    enabled: !!account,
  });
  if (!account && !dashboard.identity.isPending) return <section className="question-empty glass"><h1>Your submission history</h1><p>Sign in to view your evaluated answers.</p><Link className="button button-primary" href="/login?redirect=%2Fsubmissions">Sign in</Link></section>;
  return (
    <div className="question-page">
      <header className="question-page-heading">
        <div>
          <h1>
            Your submissions<span>.</span>
          </h1>
          <p>Backend results pinned to the question version you answered.</p>
        </div>
        <Link className="button button-secondary" href="/questions">
          Question bank <ArrowRight size={15} />
        </Link>
      </header>
      {history.isPending ? (
        <p role="status">Loading submissions…</p>
      ) : history.isError ? (
        <p className="question-alert" role="alert">
          {questionError(history.error)}
        </p>
      ) : !history.data.length ? (
        <section className="question-empty glass">
          <h2>Your first answer starts here.</h2>
          <p>
            Choose a published question and submit an answer to see your
            evaluated result.
          </p>
        </section>
      ) : (
        <div className="question-list">
          {history.data.map((item) => (
            <Link
              className="question-list-item glass"
              key={item.id}
              href={"/submissions/" + item.id}
            >
              <div>
                <h2>
                  {item.result?.verdict.replaceAll("_", " ") || item.state}
                </h2>
                <p>
                  {new Date(item.createdAt).toLocaleString()} ·{" "}
                  {item.evaluatorVersion}
                </p>
              </div>
              <span>
                {item.result ? item.result.score + "/100" : "No grade yet"}
              </span>
              <ArrowRight size={15} />
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
