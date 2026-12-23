# The Claude bridge

```mermaid
sequenceDiagram
  participant W as Wearables Hub
  participant P as Claude Bridge app
  participant R as Relay (Supabase)
  participant C as Claude (chat)
  P->>R: bridge_start(session id, token)
  Note over P: shows a session code
  P-->>C: you paste the session code into the chat
  C->>R: encrypted "hello"
  P->>R: bridge_poll every 2 seconds
  Note over P: "Claude wants to connect" - Approve or Refuse
  P->>W: for example "ring.measure" (same-key apps only)
  W-->>P: readings
  P->>R: encrypted reply
  C->>R: reads it, then sends the next command
  P->>R: bridge_end (the relay deletes everything)
```

## Security

- **Session code:** a random 256-bit secret, new each time. Whoever has it can talk to the app until the session ends, so paste it only into your own chat. The relay never sees it.
- **Encryption:** AES-256-GCM, with a separate key for each direction made from the secret with HMAC-SHA256. Rising message numbers stop an old message being played back.
- **Relay:** the phone can call only four functions, and each needs the session token. The tables are in a schema the API doesn't expose. Sessions expire after 35 minutes.
- **Commands:** a fixed list in `Commands.kt`. There is no shell, no screen control and no access to other apps.

| Command | Asks each time? |
|---|---|
| `status`, `log` | No |
| `ring.*`, `band.*` (connect, refresh, measure, capture) | No |
| `files.list`, `files.read` in the one folder you chose | No |
| `files.add` (new files only) | **Yes** |
| `app.update` (`wearables-hub` or `claude-bridge` from this repository's releases, checksum checked) | **Yes**, and then Android asks too |

## Setting up the relay

1. Create a Supabase project and run `relay/001_relay.sql`.
2. Make the setup code: `wearhub-relay:` followed by the unpadded base64url of `PROJECT_URL|PUBLISHABLE_KEY`.
3. Paste it into the app once.

## Claude's end

`tools/bridge.py seal CODE N COMMAND [ARGS]` prints the SQL that queues a command. N starts at 1 and must rise.
Replies: `select body from bridge.messages where session_id = '...' and not to_phone order by id`, then `tools/bridge.py open CODE`.
Delete replies once they are read.
