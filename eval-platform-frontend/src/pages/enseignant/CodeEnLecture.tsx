import Editor from "@monaco-editor/react"
// Monaco livré avec l'application (pas de CDN), comme pour l'épreuve
import "@/lib/monaco"
import { LANGAGES_LABELS } from "@/lib/langages"

/**
 * Code de l'étudiant dans Monaco, en lecture seule : même coloration et même thème que pendant l'épreuve. Jamais
 * exécuté ici. Hauteur ajustée au code (3 à 30 lignes visibles, défilement au-delà).
 */
export default function CodeEnLecture({ code, langage }: { code: string; langage: string | null }) {
  const lignes = Math.min(Math.max(code.split("\n").length, 3), 30)
  return (
    <div className="overflow-hidden rounded-xl border border-border/60">
      <Editor
        height={`${lignes * 19 + 16}px`}
        language={langage ?? "plaintext"}
        value={code}
        theme="vs-dark"
        loading={<pre className="p-3 font-mono text-xs whitespace-pre-wrap">{code}</pre>}
        options={{
          readOnly: true,
          domReadOnly: true,
          ariaLabel: `Code de l'étudiant${langage ? ` (${LANGAGES_LABELS[langage] ?? langage})` : ""}, en lecture seule`,
          minimap: { enabled: false },
          fontSize: 13,
          scrollBeyondLastLine: false,
          renderLineHighlight: "none",
          contextmenu: false,
          padding: { top: 8, bottom: 8 },
        }}
      />
    </div>
  )
}
