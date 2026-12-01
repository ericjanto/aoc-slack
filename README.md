# AoC → ntfy

An Advent of Code private-leaderboard bot that publishes notifications to
[ntfy](https://ntfy.sh/) instead of Slack:

- New puzzle parts solved, checked every 15 minutes.
- A daily leaderboard, ranked by local score or stars.

Messages use UTF-8 plain text, including actual emoji rather than Slack markup.
Large rankings are split into numbered notifications of at most 4,096 bytes so
ntfy does not turn them into attachments. Empty new-star updates are not sent.
HTTP publishing failures propagate; a failed new-star update is retried on the
next poll because the previous leaderboard snapshot is retained. If a multi-part
message fails midway, already-delivered parts may be duplicated on the next poll.

## Set up ntfy

1. Choose a hard-to-guess topic, for example `aoc-team-<random-string>`.
2. Subscribe to `https://ntfy.sh/<your-topic>` in the ntfy web, Android or iOS app.
3. Set `AOC_NTFY_URL` to that **full topic URL**. A self-hosted ntfy server works too.
4. For a protected topic, set `AOC_NTFY_TOKEN` to an access token authorized to publish.

Public ntfy.sh topics are not private: anyone who knows the topic name can read
and publish messages. Use topic access controls for confidential leaderboards.
Use HTTPS when sending credentials over the network.

## Configuration

The existing `AOC_SLACK_*` names for Advent of Code configuration are retained to
avoid changing your leaderboard, session and scheduling settings. They no longer
imply Slack output. `AOC_SLACK_WEBHOOK_URL` is no longer used or required.

| Variable | Description |
|---|---|
| `AOC_SLACK_LEADERBOARD_ID` (required) | Private Advent of Code leaderboard ID. |
| `AOC_SLACK_SESSION` (required) | The value of your Advent of Code `session` cookie. |
| `AOC_NTFY_URL` (required) | Full topic URL, such as `https://ntfy.sh/your-topic`. No query string, fragment or embedded credentials. |
| `AOC_NTFY_TOKEN` | Optional ntfy bearer access token. Defaults to no authentication. |
| `AOC_SLACK_YEAR` | AoC year. Defaults to the current year. |
| `AOC_SLACK_STARS_CRON` | Spring cron expression for checking new stars. Default: `0 0/15 * * * ?` (every 15 minutes). Do not poll more frequently, per AoC's API guidance. |
| `AOC_SLACK_LEADERBOARD_CRON` | Spring cron expression for the daily ranking. Default: `0 0 5 * * ?` (05:00 UTC with the image's default timezone). |
| `AOC_SLACK_ONLY_ACTIVE_USERS` | Display only members with local score greater than zero. Default: `false`. |
| `AOC_SLACK_USE_STARS` | Rank and display by stars if `true`, otherwise by local score. Default: `false`. |

Both cron expressions follow the JVM's timezone. Notifications go to the same
ntfy topic. The bot fetches an initial leaderboard at startup and then reports
changes, not historical stars. Its snapshot is in memory, not persisted.

## Run the published Docker image

The public [Docker Hub image](https://hub.docker.com/r/jantoeric/aoc-ntfy) is
`jantoeric/aoc-ntfy:latest`. It supports **Linux AMD64 and ARM64**; Docker selects
the correct architecture automatically. No local build or registry login is required.

Create a local `.env` file with your own values:

```dotenv
AOC_SLACK_LEADERBOARD_ID=REPLACE_WITH_YOUR_LEADERBOARD_ID
AOC_SLACK_SESSION=REPLACE_WITH_YOUR_AOC_SESSION
AOC_NTFY_URL=https://ntfy.sh/REPLACE_WITH_YOUR_UNIQUE_TOPIC
# Optional for protected topics:
# AOC_NTFY_TOKEN=tk_REPLACE_WITH_YOUR_TOKEN
# AOC_SLACK_YEAR=2026
```

Then run:

```sh
chmod 600 .env
docker pull jantoeric/aoc-ntfy:latest
docker run -d --name aoc-ntfy --restart unless-stopped \
  --env-file .env jantoeric/aoc-ntfy:latest
```

The year defaults to the current year. Follow logs with `docker logs -f aoc-ntfy`.
The bot does not send a notification at startup; new-star alerts and daily rankings
follow the configured schedules.

## Docker Compose (local build)

Edit the placeholders in `docker-compose.yml`, then run:

```sh
docker compose up -d --build
```

The multi-stage Dockerfile builds and tests the app with Java 17 and then packages
it in a Java 17 runtime image. A Java/Gradle installation on the host is not required.
Do not commit real AoC cookies or ntfy tokens to source control.

## Portainer

The old `jantoeric/aoc-slack:latest` image cannot publish to ntfy. Use the public
`jantoeric/aoc-ntfy:latest` image instead; no local build or image transfer is needed.

Paste the following into a Portainer **Stack** and replace the placeholders:

```yaml
services:
  aoc-ntfy:
    image: jantoeric/aoc-ntfy:latest
    container_name: aoc-ntfy
    environment:
      AOC_SLACK_LEADERBOARD_ID: "REPLACE_WITH_YOUR_LEADERBOARD_ID"
      AOC_SLACK_SESSION: "PASTE_NEW_AOC_SESSION_HERE"
      AOC_SLACK_YEAR: "2026"
      AOC_NTFY_URL: "https://ntfy.sh/REPLACE_WITH_YOUR_UNIQUE_TOPIC"
      # AOC_NTFY_TOKEN: "tk_REPLACE_WITH_YOUR_TOKEN"
    network_mode: host
    restart: always
```

Enable **Re-pull image** when updating the stack to fetch the current `latest` image.
Stop the old Slack stack before deploying this one (both use host networking and
the app listens on port 8080).

## Development and tests

With Java 17 installed:

```sh
./gradlew test bootJar
```

Or use Docker to run the same tests without installing Java:

```sh
docker run --rm -v "$PWD:/workspace" -w /workspace gradle:8.4-jdk17 \
  gradle --no-daemon test bootJar
```

Tests exercise publishing against a local HTTP server, authentication, error
handling, Unicode/large-message splitting, ranking, and new-star deduplication.
They never send messages to ntfy.sh or use a real Advent of Code session.
