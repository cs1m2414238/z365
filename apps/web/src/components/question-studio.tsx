import { lazy, Suspense, useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  ArrowRight,
  Check,
  Code2,
  FileCheck2,
  Plus,
  Save,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import Link from "@/components/ui/link";
import { Button } from "@/components/ui/button";
import { useDashboard } from "@/lib/dashboard-context";
import {
  formats,
  newQuestion,
  questionApi,
  questionError,
  questionTypes,
  type QuestionDefinition,
  type QuestionVersion,
} from "@/lib/api/questions";
const CodeEditor = lazy(() =>
  import("@/components/code-editor").then((module) => ({
    default: module.CodeEditor,
  })),
);
function Editor(props: React.ComponentProps<typeof CodeEditor>) {
  return (
    <Suspense
      fallback={<pre className="question-code-fallback">{props.value}</pre>}
    >
      <CodeEditor {...props} />
    </Suspense>
  );
}
const tabs = ["Content", "Answer key", "Validation"] as const;

export function QuestionStudio() {
  const dashboard = useDashboard();
  const client = useQueryClient();
  const account = dashboard.source === "api" ? dashboard.record?.id : undefined;
  const access = useQuery({
    queryKey: ["studio-access", account],
    queryFn: ({ signal }) => questionApi.access(signal),
    enabled: !!account,
    retry: false,
  });
  const versions = useQuery({
    queryKey: ["studio-versions", account],
    queryFn: ({ signal }) => questionApi.studio(signal),
    enabled: !!account && !!access.data?.author,
    retry: false,
  });
  const [selected, setSelected] = useState<string>();
  const [brief, setBrief] = useState("");
  const assisted = useMutation({
    mutationFn: () => questionApi.assist(brief),
    onSuccess: (version) => {
      setSelected(version.id);
      void client.invalidateQueries({ queryKey: ["studio-versions", account] });
    },
  });
  const [type, setType] = useState<QuestionDefinition["type"]>("COMPREHENSION");
  const [source,setSource]=useState("COMMUNITY");
  const collection=useMutation({
    mutationFn:questionApi.importCollection,
    onSuccess:()=>{void client.invalidateQueries({queryKey:["studio-versions",account]});},
  });
  const codingStarter = useMutation({
    mutationFn: questionApi.importCodingStarter,
    onSuccess: () => { void client.invalidateQueries({ queryKey: ["studio-versions", account] }); },
  });
  const create = useMutation({
    mutationFn: () => questionApi.create(newQuestion(type),source),
    onSuccess: (version) => {
      setSelected(version.id);
      void client.invalidateQueries({ queryKey: ["studio-versions", account] });
    },
  });
  const version = versions.data?.find((item) => item.id === selected);
  if (dashboard.identity.isPending || (access.isPending && !!account))
    return (
      <p role="status" className="question-empty glass">
        Checking Studio access…
      </p>
    );
  if (!account || access.isError || !access.data?.author)
    return (
      <section className="question-empty glass">
        <ShieldCheck size={32} />
        <h1>Question Studio</h1>
        <p>
          Sign in to contribute questions, solutions and tests. Every contribution
          goes through validation and independent review.
        </p>
        <Link
          className="button button-primary"
          href="/login?redirect=%2Fstudio%2Fquestions"
        >
          Sign in to contribute <ArrowRight size={15} />
        </Link>
        <Link className="question-inline-link" href="/questions">
          Back to the question bank
        </Link>
      </section>
    );
  return (
    <div className="question-page">
      <header className="question-page-heading">
        <div>
          <span className="question-overline">
            AUTHOR WITH INTENT. PUBLISH WITH CONFIDENCE.
          </span>
          <h1>
            Question Studio<span>.</span>
          </h1>
          <p>
            Draft → validate → independent review → publish. Every version stays
            traceable. Your username is shown on published contributions.
          </p>
        </div>
        <Link className="button button-secondary" href="/questions">
          <ArrowLeft size={14} /> Question bank
        </Link>
      </header>
      <div className="question-studio-grid">
        <aside className="studio-sidebar glass">
          {access.data.curator && <details className="studio-ai-assist">
            <summary>Official starter collection</summary>
            <p className="question-muted">40 AI-assisted comprehension drafts across DSA, frameworks, debugging and testing concepts. Import runs real reference checks and submits them for independent review. It publishes nothing.</p>
            <Button size="sm" disabled={collection.isPending} onClick={()=>collection.mutate()}>{collection.isPending?"Validating collection…":"Import for review"}</Button>
            {collection.data && <p role="status">{collection.data.alreadyImported?"This collection was already imported.":`${collection.data.imported} validated drafts are ready for review.`}</p>}
            {collection.isError && <p role="alert" className="question-alert">{questionError(collection.error)}</p>}
          </details>}
          {access.data.curator && (
            <details className="studio-ai-assist">
              <summary>Python starter questions</summary>
              <p className="question-muted">Import three coding drafts. Validate with the qualified runner, then request review.</p>
              <Button size="sm" disabled={codingStarter.isPending} onClick={() => codingStarter.mutate()}>
                {codingStarter.isPending ? "Importing…" : "Import coding drafts"}
              </Button>
              {codingStarter.data && <p role="status">{codingStarter.data.alreadyImported
                ? "Python starter questions were already imported."
                : `${codingStarter.data.imported} coding drafts imported.`}</p>}
              {codingStarter.isError && <p role="alert" className="question-alert">{questionError(codingStarter.error)}</p>}
            </details>
          )}
          {access.data.aiDrafting && (
            <details className="studio-ai-assist">
              <summary>Draft with AI</summary>
              <p className="question-muted">
                Your brief is sent to the configured drafting provider.
                Generated content stays in draft until validation and
                independent approval.
              </p>
              <label className="question-field">
                Question brief
                <textarea
                  maxLength={6000}
                  value={brief}
                  onChange={(event) => setBrief(event.target.value)}
                  placeholder="Describe a code-reading concept to assess…"
                />
              </label>
              <Button
                size="sm"
                disabled={assisted.isPending || !brief.trim()}
                onClick={() => assisted.mutate()}
              >
                {assisted.isPending ? "Drafting…" : "Generate draft"}
              </Button>
              {assisted.isError && (
                <p role="alert" className="question-alert">
                  {questionError(assisted.error)}
                </p>
              )}
            </details>
          )}
          <div className="studio-sidebar-heading">
            <FileCheck2 size={17} />
            <h2>{access.data.reviewer ? "Review & versions" : "Your versions"}</h2>
          </div>
          <label className="question-field">
            New question type
            <select
              value={type}
              onChange={(event) =>
                setType(event.target.value as QuestionDefinition["type"])
              }
            >
              {questionTypes.map((item) => (
                <option key={item}>{item}</option>
              ))}
            </select>
          </label>
          {access.data.curator && <label className="question-field">New question source<select value={source} onChange={(event)=>setSource(event.target.value)}><option value="COMMUNITY">Community</option><option value="OFFICIAL">Z365 Official</option></select></label>}
          <Button
            onClick={() => create.mutate()}
            disabled={create.isPending}
            className="full-width"
          >
            <Plus size={14} /> New draft
          </Button>
          {create.isError && (
            <p role="alert" className="question-alert">
              {questionError(create.error)}
            </p>
          )}
          {versions.isPending ? (
            <p role="status" className="question-muted">
              Loading versions…
            </p>
          ) : versions.isError ? (
            <p role="alert" className="question-alert">
              {questionError(versions.error)}
            </p>
          ) : !versions.data.length ? (
            <p className="question-muted">
              Create a draft to start authoring. Nothing is published
              automatically.
            </p>
          ) : (
            <nav aria-label="Question versions">
              {versions.data.map((item) => (
                <button
                  key={item.id}
                  className={selected === item.id ? "active" : ""}
                  onClick={() => setSelected(item.id)}
                >
                  <span>
                    {item.definition.type} · v{item.number}
                  </span>
                  <strong>{item.definition.title}</strong>
                  <small>{item.status.replaceAll("_", " ")}</small>
                </button>
              ))}
            </nav>
          )}
        </aside>
        {version ? (
          <StudioEditor
            key={version.id}
            initial={version}
            account={account}
            canReview={access.data.reviewer}
            onVersion={(next) => {
              setSelected(next.id);
              void client.invalidateQueries({
                queryKey: ["studio-versions", account],
              });
            }}
          />
        ) : (
          <section className="studio-placeholder glass">
            <Code2 size={34} />
            <h2>Good questions build better engineers.</h2>
            <p>
              Select a version or create your first draft. Reference answers and
              hidden checks remain private to their author and authorized reviewers.
            </p>
            <div className="studio-pipeline">
              {["Draft", "Validate", "Review", "Publish"].map((item, index) => (
                <span key={item}>
                  <b>{index + 1}</b>
                  {item}
                </span>
              ))}
            </div>
          </section>
        )}
      </div>
    </div>
  );
}

function StudioEditor({
  initial,
  account,
  canReview,
  onVersion,
}: {
  initial: QuestionVersion;
  account: string;
  canReview: boolean;
  onVersion: (version: QuestionVersion) => void;
}) {
  const [version, setVersion] = useState(initial);
  const [draft, setDraft] = useState(initial.definition);
  const [tab, setTab] = useState<(typeof tabs)[number]>("Content");
  const [language, setLanguage] = useState(
    initial.definition.languages[0] || "python3",
  );
  const [note, setNote] = useState("");
  const [jsonError, setJsonError] = useState("");
  const [topicsText, setTopicsText] = useState(
    initial.definition.topics.join(", "),
  );
  const [failureText, setFailureText] = useState(
    JSON.stringify(initial.definition.failureCases, null, 2),
  );
  const owner = version.authorId === account;
  const editable = owner && version.status === "DRAFT";
  const dirty = JSON.stringify(draft) !== JSON.stringify(version.definition);
  useEffect(() => {
    if (initial.revision > version.revision && !dirty) {
      setVersion(initial);
      setDraft(initial.definition);
    }
  }, [initial, version.revision, dirty]);
  const action = useMutation({
    mutationFn: async (command: string) => {
      let current = version;
      if (command === "save" || (command === "validate" && dirty)) {
        current = await questionApi.save(version, draft);
      }
      return command === "save"
        ? current
        : questionApi.action(current, command, note);
    },
    onSuccess: (next) => {
      setVersion(next);
      setDraft(next.definition);
      setTopicsText(next.definition.topics.join(", "));
      setFailureText(JSON.stringify(next.definition.failureCases, null, 2));
      setJsonError("");
      onVersion(next);
    },
  });
  const audit = useQuery({
    queryKey: ["studio-audit", account, version.id, version.revision],
    queryFn: () => questionApi.audit(version.id),
  });
  function change<K extends keyof QuestionDefinition>(
    key: K,
    value: QuestionDefinition[K],
  ) {
    setDraft((current) => ({ ...current, [key]: value }));
  }
  function prompt(
    index: number,
    patch: Partial<QuestionDefinition["prompts"][number]>,
  ) {
    change(
      "prompts",
      draft.prompts.map((item, i) =>
        i === index ? { ...item, ...patch } : item,
      ),
    );
  }
  function jsonField(key: "failureCases", text: string) {
    setFailureText(text);
    try {
      const value = JSON.parse(text);
      if (!Array.isArray(value)) throw Error("Use a JSON array.");
      change(key, value);
      setJsonError("");
    } catch (error) {
      setJsonError(error instanceof Error ? error.message : "Invalid JSON.");
    }
  }
  return (
    <section className="studio-editor glass">
      <div className="studio-editor-heading">
        <div>
          <span className="question-overline">
            {version.definition.type} · VERSION {version.number} · REVISION{" "}
            {version.revision}
          </span>
          <h2>{version.definition.title}</h2>
        </div>
        <span className={"studio-status " + version.status.toLowerCase()}>
          {version.status.replaceAll("_", " ")}
        </span>
      </div>
      <div className="studio-toolbar">
        <div
          className="question-track-tabs"
          role="group"
          aria-label="Editor sections"
        >
          {tabs.map((item) => (
            <button
              type="button"
              key={item}
              aria-pressed={tab === item}
              onClick={() => setTab(item)}
            >
              {item}
            </button>
          ))}
        </div>
        <div className="question-actions">
          {editable && (
            <Button
              size="sm"
              variant="secondary"
              disabled={!dirty || action.isPending || !!jsonError}
              onClick={() => action.mutate("save")}
            >
              <Save size={14} /> Save draft
            </Button>
          )}
          {owner && !editable && (
            <Button
              size="sm"
              variant="secondary"
              disabled={action.isPending}
              onClick={() => action.mutate("fork")}
            >
              <Plus size={14} /> New version
            </Button>
          )}
        </div>
      </div>
      {action.isError && (
        <p role="alert" className="question-alert">
          {questionError(action.error)}
        </p>
      )}
      {dirty && (
        <p className="studio-unsaved">
          Unsaved changes. Publishing controls use the saved, validated version.
        </p>
      )}
      {tab === "Content" && (
        <div className="studio-form">
          <label className="question-field">
            Title
            <input
              maxLength={150}
              value={draft.title}
              disabled={!editable}
              onChange={(event) => change("title", event.target.value)}
            />
          </label>
          <div className="studio-field-row">
            <label className="question-field">
              Difficulty
              <select
                value={draft.difficulty}
                disabled={!editable}
                onChange={(event) =>
                  change(
                    "difficulty",
                    event.target.value as QuestionDefinition["difficulty"],
                  )
                }
              >
                {["EASY", "MEDIUM", "HARD"].map((value) => (
                  <option key={value}>{value}</option>
                ))}
              </select>
            </label>
            <label className="question-field">
              Topics · comma separated
              <input
                maxLength={300}
                value={topicsText}
                disabled={!editable}
                onChange={(event) => {
                  setTopicsText(event.target.value);
                  change(
                    "topics",
                    event.target.value
                      .split(",")
                      .map((value) => value.trim())
                      .filter(Boolean),
                  );
                }}
              />
            </label>
          </div>
          <label className="question-field">
            Question statement
            <textarea
              rows={5}
              maxLength={24000}
              disabled={!editable}
              value={draft.statement}
              onChange={(event) => change("statement", event.target.value)}
            />
          </label>
          <label className="question-field">
            Languages
            <select
              multiple
              aria-label="Allowed languages"
              disabled={!editable}
              value={draft.languages}
              onChange={(event) =>
                change(
                  "languages",
                  Array.from(
                    event.target.selectedOptions,
                    (option) => option.value,
                  ),
                )
              }
            >
              {["python3", "javascript", "java21"].map((value) => (
                <option key={value}>{value}</option>
              ))}
            </select>
            <small>
              Code execution is disabled by default. An operator must qualify a
              separate runner before enabling coding and debugging submissions.
            </small>
          </label>
          <div className="studio-code-label">
            <strong>
              {draft.type === "COMPREHENSION"
                ? "Learner context code"
                : "Learner starter code"}
            </strong>
            <select
              aria-label="Editor language"
              value={language}
              onChange={(event) => setLanguage(event.target.value)}
            >
              {["python3", "javascript", "java21"].map((value) => (
                <option key={value}>{value}</option>
              ))}
            </select>
          </div>
          <Editor
            label="Question code editor"
            language={language}
            value={
              draft.type === "COMPREHENSION"
                ? draft.contextCode
                : draft.starterCode[language] || ""
            }
            readOnly={!editable}
            onChange={(value) =>
              draft.type === "COMPREHENSION"
                ? change("contextCode", value)
                : change("starterCode", {
                    ...draft.starterCode,
                    [language]: value,
                  })
            }
          />
          <label className="studio-ai-label">
            <input
              type="checkbox"
              checked={draft.aiAssisted}
              disabled={!editable}
              onChange={(event) => change("aiAssisted", event.target.checked)}
            />
            This draft includes AI-assisted content. Validation and independent
            approval are still required.
          </label>
        </div>
      )}
      {tab === "Answer key" && (
        <div className="studio-form">
          <div className="studio-private-note">
            <ShieldCheck size={16} />
            <span>
              Staff-only answer key. These fields are excluded from learner
              responses.
            </span>
          </div>
          {draft.type === "COMPREHENSION" ? (
            <>
              {draft.prompts.map((item, index) => (
                <fieldset className="studio-prompt-editor" key={item.id}>
                  <legend>
                    Prompt {index + 1} · {item.id}
                  </legend>
                  <label className="question-field">
                    Prompt text
                    <textarea
                      rows={2}
                      disabled={!editable}
                      value={item.text}
                      maxLength={6000}
                      onChange={(event) =>
                        prompt(index, { text: event.target.value })
                      }
                    />
                  </label>
                  <div className="studio-field-row">
                    <label className="question-field">
                      Response format
                      <select
                        disabled={!editable}
                        value={item.format}
                        onChange={(event) =>
                          prompt(index, {
                            format: event.target.value as typeof item.format,
                            acceptedAnswers: [],
                            choices:
                              event.target.value === "SHORT_TEXT"
                                ? []
                                : [
                                    { id: "a", text: "" },
                                    { id: "b", text: "" },
                                  ],
                          })
                        }
                      >
                        {formats.map((format) => (
                          <option key={format}>{format}</option>
                        ))}
                      </select>
                    </label>
                    <label className="question-field">
                      Weight
                      <input
                        disabled={!editable}
                        type="number"
                        min={1}
                        max={100}
                        value={item.weight}
                        onChange={(event) =>
                          prompt(index, { weight: Number(event.target.value) })
                        }
                      />
                    </label>
                  </div>
                  {item.format === "SHORT_TEXT" ? (
                    <label className="question-field">
                      Accepted terms · one per line
                      <textarea
                        disabled={!editable}
                        value={item.acceptedAnswers.join("\n")}
                        onChange={(event) =>
                          prompt(index, {
                            acceptedAnswers: event.target.value.split("\n"),
                          })
                        }
                      />
                    </label>
                  ) : (
                    <div className="studio-choices">
                      {item.choices.map((choice, choiceIndex) => (
                        <label key={choice.id}>
                          <input
                            aria-label={
                              "Correct choice " + choice.id + " for " + item.id
                            }
                            type={
                              item.format === "SINGLE_CHOICE"
                                ? "radio"
                                : "checkbox"
                            }
                            name={"key-" + item.id}
                            disabled={!editable}
                            checked={item.acceptedAnswers.includes(choice.id)}
                            onChange={(event) =>
                              prompt(index, {
                                acceptedAnswers:
                                  item.format === "SINGLE_CHOICE"
                                    ? [choice.id]
                                    : event.target.checked
                                      ? [...item.acceptedAnswers, choice.id]
                                      : item.acceptedAnswers.filter(
                                          (id) => id !== choice.id,
                                        ),
                              })
                            }
                          />
                          <span>{choice.id}</span>
                          <input
                            aria-label={
                              "Choice " + choice.id + " text for " + item.id
                            }
                            disabled={!editable}
                            maxLength={2000}
                            value={choice.text}
                            onChange={(event) =>
                              prompt(index, {
                                choices: item.choices.map((value, i) =>
                                  i === choiceIndex
                                    ? { ...value, text: event.target.value }
                                    : value,
                                ),
                              })
                            }
                          />
                        </label>
                      ))}
                      {editable && item.choices.length < 12 && (
                        <button
                          type="button"
                          className="question-inline-link"
                          onClick={() =>
                            prompt(index, {
                              choices: [
                                ...item.choices,
                                {
                                  id: "choice-" + (item.choices.length + 1),
                                  text: "",
                                },
                              ],
                            })
                          }
                        >
                          <Plus size={13} /> Add choice
                        </button>
                      )}
                    </div>
                  )}
                  {editable && (
                    <button
                      className="studio-remove"
                      type="button"
                      onClick={() =>
                        change(
                          "prompts",
                          draft.prompts.filter((_, i) => i !== index),
                        )
                      }
                    >
                      <Trash2 size={12} /> Remove prompt
                    </button>
                  )}
                </fieldset>
              ))}
              {editable && draft.prompts.length < 20 && (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() =>
                    change("prompts", [
                      ...draft.prompts,
                      {
                        id: crypto.randomUUID().slice(0, 8),
                        text: "",
                        format: "SHORT_TEXT",
                        choices: [],
                        acceptedAnswers: [],
                        weight: 1,
                      },
                    ])
                  }
                >
                  <Plus size={13} /> Add prompt
                </Button>
              )}
            </>
          ) : (
            <>
              <div className="studio-code-label">
                <strong>Reference solution · {language}</strong>
              </div>
              <Editor
                label="Private reference solution"
                language={language}
                readOnly={!editable}
                value={draft.referenceSolutions[language] || ""}
                onChange={(value) =>
                  change("referenceSolutions", {
                    ...draft.referenceSolutions,
                    [language]: value,
                  })
                }
              />
              <div className="studio-field-row">
                <label className="question-field">
                  Wall limit · ms
                  <input
                    type="number"
                    min={250}
                    max={5000}
                    disabled={!editable}
                    value={draft.timeLimitMs}
                    onChange={(event) =>
                      change("timeLimitMs", Number(event.target.value))
                    }
                  />
                </label>
                <label className="question-field">
                  Memory · MB
                  <input
                    type="number"
                    min={64}
                    max={256}
                    disabled={!editable}
                    value={draft.memoryLimitMb}
                    onChange={(event) =>
                      change("memoryLimitMb", Number(event.target.value))
                    }
                  />
                </label>
              </div>
              <h3>Test cases</h3>
              {draft.tests.map((test, index) => (
                <fieldset className="studio-prompt-editor" key={test.id}>
                  <legend>{test.id}</legend>
                  <label className="studio-ai-label">
                    <input
                      type="checkbox"
                      checked={test.visible}
                      disabled={!editable}
                      onChange={(event) =>
                        change(
                          "tests",
                          draft.tests.map((value, i) =>
                            i === index
                              ? { ...value, visible: event.target.checked }
                              : value,
                          ),
                        )
                      }
                    />
                    Public example · unchecked tests stay hidden
                  </label>
                  <div className="studio-field-row">
                    <label className="question-field">
                      Input
                      <textarea
                        disabled={!editable}
                        value={test.input}
                        maxLength={8000}
                        onChange={(event) =>
                          change(
                            "tests",
                            draft.tests.map((value, i) =>
                              i === index
                                ? { ...value, input: event.target.value }
                                : value,
                            ),
                          )
                        }
                      />
                    </label>
                    <label className="question-field">
                      Expected stdout
                      <textarea
                        disabled={!editable}
                        value={test.expectedOutput}
                        maxLength={8000}
                        onChange={(event) =>
                          change(
                            "tests",
                            draft.tests.map((value, i) =>
                              i === index
                                ? {
                                    ...value,
                                    expectedOutput: event.target.value,
                                  }
                                : value,
                            ),
                          )
                        }
                      />
                    </label>
                  </div>
                  {editable && (
                    <button
                      type="button"
                      className="studio-remove"
                      onClick={() =>
                        change(
                          "tests",
                          draft.tests.filter((_, i) => i !== index),
                        )
                      }
                    >
                      <Trash2 size={12} /> Remove case
                    </button>
                  )}
                </fieldset>
              ))}
              {editable && draft.tests.length < 10 && (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() =>
                    change("tests", [
                      ...draft.tests,
                      {
                        id: "test-" + crypto.randomUUID().slice(0, 8),
                        input: "",
                        expectedOutput: "",
                        visible: false,
                      },
                    ])
                  }
                >
                  <Plus size={13} /> Add test
                </Button>
              )}
            </>
          )}
          <label className="question-field">
            Learner-facing explanation
            <textarea
              rows={4}
              maxLength={6000}
              disabled={!editable}
              value={draft.learnerExplanation}
              onChange={(event) =>
                change("learnerExplanation", event.target.value)
              }
            />
            <small>
              Returned after evaluation. Explain the concept without disclosing
              hidden tests, answer keys, or reference programs.
            </small>
          </label>
        </div>
      )}
      {tab === "Validation" && (
        <div className="studio-form">
          <p className="question-muted">The bot checks reference correctness, expected failure verdicts, duplicate content and fixture counts. Reviewers assess difficulty and conceptual edge cases. A Verified badge additionally requires two distinct failure fixtures, a substantive explanation, and either two prompts or four execution tests with two hidden cases.</p>
          <h3>Intended failure cases</h3>
          <p className="question-muted">
            {draft.type === "COMPREHENSION"
              ? 'Use answers keyed by prompt ID, for example [{"name":"wrong concept","answers":{"p1":["b"]},"source":"","language":""}].'
              : 'Use a program that must fail, for example [{"name":"constant output","answers":{},"source":"print(0)","language":"python3"}].'}
          </p>
          <Editor
            label="Intended failure cases JSON"
            language="json"
            value={failureText}
            readOnly={!editable}
            onChange={(text) => jsonField("failureCases", text)}
            height={260}
          />
          {jsonError && (
            <p role="alert" className="question-alert">
              {jsonError}
            </p>
          )}
          <div className="studio-validation-report">
            <h3>Validation report</h3>
            {version.validation ? (
              <>
                <span
                  className={
                    version.validation.passed
                      ? "studio-check-passed"
                      : "question-alert"
                  }
                >
                  {version.validation.passed
                    ? "Passed"
                    : "Not ready for review"}
                </span>
                <ul>
                  {version.validation.checks.map((check) => (
                    <li key={check}>{check}</li>
                  ))}
                </ul>
                <p className="question-muted">
                  {version.validation.evaluatorVersion} ·{" "}
                  {version.validation.contentHash}
                </p>
              </>
            ) : (
              <p className="question-muted">
                No validation report for this saved revision.
              </p>
            )}
          </div>
          {owner && version.status === "VALIDATING" && (
            <Button
              variant="secondary"
              disabled={action.isPending}
              onClick={() => action.mutate("recover-validation")}
            >
              Recover interrupted validation after five minutes
            </Button>
          )}
          <label className="question-field">
            Review note
            <textarea
              value={note}
              maxLength={2000}
              onChange={(event) => setNote(event.target.value)}
              placeholder="Explain the validation and content review you performed."
            />
          </label>
          {version.reviewNote && (
            <p className="studio-review-note">
              <strong>Last review</strong>
              {version.reviewNote}
            </p>
          )}
          <div className="studio-audit">
            <h3>Audit history</h3>
            {audit.isPending ? (
              <p role="status">Loading audit trail…</p>
            ) : audit.isError ? (
              <p className="question-alert" role="alert">
                {questionError(audit.error)}
              </p>
            ) : (
              audit.data?.map((event, index) => (
                <div key={index}>
                  <strong>{event.action.replaceAll("_", " ")}</strong>
                  <span>{event.detail}</span>
                </div>
              ))
            )}
          </div>
        </div>
      )}
      <footer className="studio-publish-bar">
        <span>
          {action.isPending
            ? "Working with the backend…"
            : dirty
              ? "Save and validate your changes."
              : version.status === "PUBLISHED"
                ? "Published content is immutable. Fork a new version to edit."
                : "Only validated versions can enter independent review."}
        </span>
        <div className="question-actions">
          {editable && (
            <Button
              disabled={action.isPending || !!jsonError}
              onClick={() => {
                setTab("Validation");
                action.mutate("validate");
              }}
            >
              <FileCheck2 size={14} /> Validate
            </Button>
          )}
          {owner && version.status === "VALIDATED" && (
            <Button
              disabled={dirty || action.isPending}
              onClick={() => action.mutate("request-review")}
            >
              Request review <ArrowRight size={14} />
            </Button>
          )}
          {canReview && !owner && version.status === "IN_REVIEW" && (
            <>
              <Button
                variant="secondary"
                disabled={note.trim().length < 10 || action.isPending}
                onClick={() => action.mutate("reject")}
              >
                Return to draft
              </Button>
              <Button
                disabled={note.trim().length < 10 || action.isPending}
                onClick={() => action.mutate("publish")}
              >
                <Check size={14} /> Approve & publish
              </Button>
            </>
          )}
          {canReview && !owner && version.status === "PUBLISHED" && !version.verified && <Button variant="secondary" disabled={note.trim().length<30 || action.isPending} onClick={()=>action.mutate("verify")}><ShieldCheck size={14} /> Award Verified badge</Button>}
          {owner && version.status === "PUBLISHED" && (
            <Button
              variant="secondary"
              disabled={action.isPending}
              onClick={() => action.mutate("archive")}
            >
              Archive
            </Button>
          )}
        </div>
      </footer>
    </section>
  );
}
