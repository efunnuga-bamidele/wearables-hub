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

## Screen access (since 1.6.0)

Off by default. To use it, the owner switches on "Claude Bridge screen access" in the phone's Accessibility settings and chooses the allowed apps in Claude Bridge.

| Command | Needs | Does |
|---|---|---|
| `screen.view` `{items, picture}` | View | The app in front, its visible items with their places, and a JPEG of the screen |
| `screen.open` `{app}` | Control | Brings an allowed app to the front |
| `screen.touch` `{x, y, to_x, to_y, ms}` | Control | A tap, long press or swipe, in real screen pixels |
| `screen.type` `{text}` | Control | Sets the text of the box with the cursor; refused for password boxes |
| `screen.key` `{key}` | Control | `back` or `home` |

View and Control are each approved on the phone once per session. Every command but `screen.open` is refused unless an allowed app is in front. `ScreenRules.NEVER` lists apps that can't be allowed at all: Claude Bridge itself, Settings, the system interface, permission prompts, installers and the Play Store. Commands run one at a time, so nothing can be tapped while an approval is waiting. A picture shows the whole screen, including notifications that appear over an allowed app.
