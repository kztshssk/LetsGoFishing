// CLAUDE.md の肥大化を止めるフック。
// Anthropic の推奨（CLAUDE.md は 1 ファイル 200 行未満）に合わせ、プロジェクトの中のすべての CLAUDE.md を対象にする。
// CLAUDE.local.md と ~/.claude/CLAUDE.md は個人の領域として対象外にする。
//
// 使い方: node claude-md-size.mjs <mode>（入力はフックの JSON を標準入力で受け取る）
//   session-start: 超えている CLAUDE.md をユーザーに警告する（stderr はユーザーに表示される）
//   pre-edit:      Edit・Write の結果が 200 行を超えるなら止める（終了コード 2）。行数が減るか変わらない編集は通す
//   pre-shell:     シェルの実行前に、CLAUDE.md の行数を一時ファイルに控える
//   post-shell:    実行後に行数が増えて 200 行を超えたら、Claude に止まるよう伝える（コマンドは取り消せない）
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { basename, join, relative, resolve } from "node:path";

const LIMIT = 200;
const TARGET = "CLAUDE.md";

const mode = process.argv[2];
const input = JSON.parse(readFileSync(0, "utf8") || "{}");
const projectDir = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();

function countLines(text) {
  if (text === "") return 0;
  const lines = text.split(/\r?\n/).length;
  return text.endsWith("\n") ? lines - 1 : lines;
}

function linesOf(path) {
  return existsSync(path) ? countLines(readFileSync(path, "utf8")) : 0;
}

// 追跡中と、.gitignore で除外されていない未追跡の CLAUDE.md（git が使えなければルートのものだけ）
function claudeMdFiles() {
  try {
    const out = execFileSync("git", ["ls-files", "-co", "--exclude-standard", "-z"], {
      cwd: projectDir,
      encoding: "utf8",
      stdio: ["ignore", "pipe", "ignore"],
    });
    return out
      .split("\0")
      .filter((p) => basename(p) === TARGET)
      .map((p) => resolve(projectDir, p));
  } catch {
    const root = join(projectDir, TARGET);
    return existsSync(root) ? [root] : [];
  }
}

function snapshot() {
  return Object.fromEntries(claudeMdFiles().map((p) => [p, linesOf(p)]));
}

function display(path) {
  return relative(projectDir, path) || path;
}

function stopMessage(path, before, after) {
  return [
    `${display(path)} が ${LIMIT} 行を超えます（${before} 行 → ${after} 行）。`,
    "CLAUDE.md の編集を中止し、ユーザーに対処を求めてください。対処の候補:",
    "  1. 人向けの説明・背景・比較は docs/ へ移す",
    "  2. AI 向けの規約は .kiro/steering/ へ移す",
    "  3. 不要な行を消す",
  ].join("\n");
}

function snapshotFile() {
  const key = `${input.session_id ?? "session"}-${input.tool_use_id ?? "last"}`.replace(/[^\w-]/g, "_");
  return join(tmpdir(), `claude-md-size-${key}.json`);
}

function applyEdit(before, toolInput) {
  const replace = (text, oldString, newString, all) =>
    all ? text.split(oldString).join(newString) : text.replace(oldString, () => newString);
  if (Array.isArray(toolInput.edits)) {
    return toolInput.edits.reduce(
      (text, e) => replace(text, e.old_string, e.new_string, e.replace_all),
      before,
    );
  }
  return replace(before, toolInput.old_string ?? "", toolInput.new_string ?? "", toolInput.replace_all);
}

switch (mode) {
  case "session-start": {
    const over = Object.entries(snapshot()).filter(([, n]) => n > LIMIT);
    if (over.length > 0) {
      const list = over.map(([p, n]) => `  ${display(p)}: ${n} 行`).join("\n");
      process.stderr.write(
        `CLAUDE.md が ${LIMIT} 行を超えています。docs/ や .kiro/steering/ へ移すか、不要な行を消してください。\n${list}\n`,
      );
    }
    process.exit(0);
  }
  case "pre-edit": {
    const toolInput = input.tool_input ?? {};
    const path = toolInput.file_path;
    if (!path || basename(path) !== TARGET) process.exit(0);
    const current = existsSync(path) ? readFileSync(path, "utf8") : "";
    const next = typeof toolInput.content === "string" ? toolInput.content : applyEdit(current, toolInput);
    const before = countLines(current);
    const after = countLines(next);
    if (after > LIMIT && after > before) {
      process.stderr.write(stopMessage(resolve(path), before, after) + "\n");
      process.exit(2);
    }
    process.exit(0);
  }
  case "pre-shell": {
    writeFileSync(snapshotFile(), JSON.stringify(snapshot()));
    process.exit(0);
  }
  case "post-shell": {
    const file = snapshotFile();
    // 実行前の控えが無ければ比べられないので、何もしない（超えたままの状態はセッションの開始時に警告する）
    if (!existsSync(file)) process.exit(0);
    const before = JSON.parse(readFileSync(file, "utf8"));
    rmSync(file, { force: true });
    const grown = Object.entries(snapshot()).filter(([p, n]) => n > LIMIT && n > (before[p] ?? 0));
    if (grown.length > 0) {
      const reason = grown.map(([p, n]) => stopMessage(p, before[p] ?? 0, n)).join("\n\n");
      process.stdout.write(JSON.stringify({ decision: "block", reason }));
    }
    process.exit(0);
  }
  default:
    process.stderr.write(`unknown mode: ${mode}\n`);
    process.exit(0);
}
