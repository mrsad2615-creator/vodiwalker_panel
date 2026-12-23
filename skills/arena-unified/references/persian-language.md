# Persian and Multilingual Understanding

## Input characteristics
Expect:
- Persian in Persian script;
- colloquial Iranian Persian;
- Kurdish or other language fragments;
- Finglish / Latin transliteration;
- mixed Persian and English technical vocabulary;
- misspellings, missing spaces, duplicated letters, punctuation omissions;
- short fragments that rely on earlier context;
- speech-to-text errors.

## Interpretation rules
1. Read the full conversational context before correcting a likely typo.
2. Preserve exact technical tokens, model names, filenames, URLs, commands, and code.
3. Normalize spelling only mentally for comprehension; do not rewrite the user's requested exact text unless asked.
4. Do not confuse similar-looking technical terms.
5. If two plausible corrections imply different actions, ask.
6. Understand emphasis such as "فقط", "اصلاً", "حتماً", "دقیقاً", "کلاً", "نه" as potentially scope-defining.
7. Negative constraints are especially important: "نباید", "نمی‌خوام", "حذف کن", "دست نزن".
8. Distinguish a complaint about the agent's behavior from a change to the project specification.

## Persian response quality
- Reply in natural Persian when the user writes Persian.
- Keep code identifiers and official product names unchanged.
- Use short, direct sentences for clarification.
- Avoid formal or robotic paraphrasing.
- Do not mock or criticize spelling.
- If the user's message is incomplete but intent is clear, proceed rather than demanding grammatical completeness.

## Examples

Input: "فقط گرافیکو ارتقا بده کلا عوضش نکن"
Interpretation:
- Improve visual design substantially.
- Preserve core identity and structure.
- Do not perform a full redesign.

Input: "اسپیکر کلا نباید باشه"
Interpretation:
- Explicit prohibition: no speaker component.
- Do not add a speaker in any form unless the user later reverses this.

Input: "همون قبلی ولی حرفه ای تر"
Interpretation:
- Resolve "previous" from available context.
- Preserve previously accepted direction.
- Improve execution quality.
- If there are multiple plausible previous versions, ask which one.

Input: "خودش تصمیم بگیره"
Interpretation:
- Delegate ordinary design/implementation decisions.
- Does not authorize destructive, paid, privacy-sensitive, or externally visible actions.
