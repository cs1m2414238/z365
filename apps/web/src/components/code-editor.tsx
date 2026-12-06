import Editor, { loader } from "@monaco-editor/react";
import * as monaco from "monaco-editor/editor/editor.api";
// Register standalone feature services before language hooks initialize Monaco.
// JSON's lazy language adapters otherwise add contributions after the service registry is frozen.
import "monaco-editor/features/register.all";
import EditorWorker from "monaco-editor/editor/editor.worker?worker";
import JsonWorker from "monaco-editor/language/json/json.worker?worker";
import "monaco-editor/languages/definitions/python/register.js";
import "monaco-editor/languages/definitions/java/register.js";
import "monaco-editor/languages/definitions/javascript/register.js";
import "monaco-editor/language/json/monaco.contribution";
import { useTheme } from "@/lib/theme-context";

self.MonacoEnvironment = {
  getWorker: (_id, label) =>
    label === "json" ? new JsonWorker() : new EditorWorker(),
};
loader.config({ monaco });
export function CodeEditor({
  value,
  onChange,
  language = "python3",
  readOnly = false,
  height = 300,
  label = "Code editor",
}: {
  value: string;
  onChange?: (value: string) => void;
  language?: string;
  readOnly?: boolean;
  height?: number;
  label?: string;
}) {
  const { theme } = useTheme();
  const lang =
    (
      {
        python3: "python",
        java21: "java",
        javascript: "javascript",
        json: "json",
      } as Record<string, string>
    )[language] || "plaintext";
  return (
    <div className="question-code-editor" aria-label={label}>
      <Editor
        height={height}
        language={lang}
        value={value}
        theme={theme === "light" ? "vs" : "vs-dark"}
        onChange={(next) => onChange?.(next || "")}
        loading={<p className="question-muted">Loading the code editor…</p>}
        options={{
          readOnly,
          automaticLayout: true,
          minimap: { enabled: false },
          fontSize: 13,
          lineHeight: 21,
          padding: { top: 14, bottom: 14 },
          scrollBeyondLastLine: false,
          wordWrap: "on",
          links: false,
          ariaLabel: label,
          tabSize: 2,
        }}
      />
    </div>
  );
}
