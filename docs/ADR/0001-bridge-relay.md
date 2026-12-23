# 1. The bridge uses a hosted relay

Date: 23 Dec 2026. Status: accepted.

**Context.** Claude needs to reach the app while the home laptop is off. The first bridge design ran on that laptop over Tailscale.

**Decision.** Pass end-to-end encrypted messages through four functions in a small Supabase project. The session secret reaches Claude by being pasted into the chat, so the relay can't read or forge messages.

**Consequences.** It works on mobile data with no computer. It needs a free Supabase project, which pauses when unused for a while. Commands take a few seconds each, because the phone checks every two seconds.
