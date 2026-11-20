# MIRA Engineering Instructions

- Report progress and results in Korean. Keep agent instructions in English.
- Implement the supplied MIRA kickoff requirements proportionally; preserve unrelated changes.
- Legacy projects under D:/Project/aiproject are read-only references. Do not copy Python backends.
- PrivateDialogueEngine must use ONLY_ON_DEVICE; never fall back to a cloud model.
- AbstractStoryPlanner accepts only typed, allowlisted game state, with no personal free text or database access.
- AI proposals are untrusted. Validate events, revisions, consent, sequence, bounds and cooldown in app code.
- Keep original messages unchanged by visual effects. Provide immediate recovery and an exit path.
- Separate history from source-aware memories. Encrypt sensitive persisted fields with Android Keystore keys.
- Never log prompts, memories, keys, App Check tokens, or generated private responses.
- Do not enable paid calls, publish, deploy, or push without explicit user authorization.
- Run core tests, debug APK build, instrumentation compilation and lint when feasible. Report exact verification limits.
- Never present scripted demo behavior as model inference or compiled instrumentation tests as device passes.
