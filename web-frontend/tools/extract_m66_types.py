from pathlib import Path

path = Path(
    r"C:\Users\tanma\.cursor\projects\c-Users-tanma-Coding-smart-factory\uploads\step_m6.6_console_ui_919c5608.plan-L1-L1044-0.md"
)
text = path.read_text(encoding="utf-8")
fence = "```ts"


def extract(after: str, before: str) -> str:
    i = text.index(after)
    j = text.index(before, i)
    sub = text[i:j]
    a = sub.index(fence) + len(fence)
    b = sub.index("```", a)
    return sub[a:b].lstrip("\n").rstrip()


out_dir = Path(__file__).resolve().parents[1] / "src" / "lib"
for name, after, before in [
    ("recipeTypes.ts", "### 2.3", "### 2.4"),
    ("batchAiTypes.ts", "### 2.4", "---\n\n## 3."),
]:
    content = extract(after, before)
    (out_dir / name).write_text(content.strip() + "\n", encoding="utf-8")
    print(name, len(content))