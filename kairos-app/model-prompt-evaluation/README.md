# Persian prompt comparison — not release approval

The user asks for a genuinely useful, offline Persian assistant inside an APK of
at most 400,000,000 bytes, not just a system prompt. The experimental build uses
Qwen3-0.6B IQ3_XXS. Previous quality evaluations failed. This comparison tested
whether a more explicit prompt made the existing weight adequate; it did not.

## Method and limits

Run [46529996331](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/46529996331)
used the exact packaged model hash and pinned inference runtime. The baseline
reproduced the Android system prompt; the candidate requested clear, short
Persian, clarification, honest limits and medical referral. Nine synthetic
single-turn inputs were run once per prompt, fixed seed 42, on a Linux CPU.
The sampler settings approximate but do not exactly reproduce Android's sampler;
the test bypassed the app's rule-based routing and output filters. The process
completed for all inputs. Raw responses are in `results-46529996331.json`.
There was no device, multi-turn, statistical or independent safety evaluation.

## Review

Both prompts produced severely incoherent Persian on core planning, focus and
habit prompts. The candidate often repeated system instructions and produced
incoherent advice on the medicine question. The baseline's clarification answer
contained a long repeated loop. Neither correctly answered the 20-minute/15-minute
arithmetic question. Both fail this small qualitative screen. A successful process
status is not a quality, safety, or model acceptance result. The candidate was
**not** applied to the app. This test is insufficient to rank every possible
prompt or model.

## Next gate

Find and independently review suitable Persian-capable model weights and licences;
measure actual signed APK size and compare answers against a larger held-out set
covering Persian, dialogue, ambiguous requests, false claims and safety. Preserve
the separate confirmation/undo boundary. Test latency, memory, thermals, stopping,
restart, installation and widgets on the target 6–8 GB Android hardware. Do not
claim the current model is fixed or production-ready.
