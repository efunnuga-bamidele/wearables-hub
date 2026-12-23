# 2. History is stored on the phone for now

Date: 23 Dec 2026. Status: accepted.

**Context.** The owner wants his databases on his home server. It can't be reached while he travels.

**Decision.** Keep the history in the app's private SQLite database. Add a copy to the home server in January.

**Consequences.** It works offline and nothing goes to a cloud. Uninstalling the app or losing the phone loses the history, so the app says so and offers CSV export.
