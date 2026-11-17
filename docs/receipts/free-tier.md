# Free cloud model limits for this project

Read 17 Nov 2026, 4:40 PM (UTC -05:00), from the Service Usage API for project `chalk-ticket-mk`
(`generate_content_free_tier_requests`, each bucket's `effectiveLimit`, read with the kit tool `read_quotas.py`). The
project is on the Spark plan with no billing account.

| Model | Requests a day | Requests a minute | One call with App Check, 17 Nov |
| --- | --- | --- | --- |
| `gemini-3.5-flash-lite` | 500 | 15 | HTTP 200, modelVersion `gemini-3.5-flash-lite` (`appcheck-gemini-3.5-flash-lite.txt`) |
| `gemini-4-hydrogen` | 20 | 5 | HTTP 200, modelVersion `gemini-4-hydrogen` (`appcheck-gemini-4-hydrogen.txt`) |
| `gemini-3.8-flash` | 20 | 5 | HTTP 503 "Deadline expired before operation could complete." at 4:44, 4:48 and 4:53 PM (`appcheck-gemini-3.8-flash.txt`) |

In every run a call with no App Check token got HTTP 401 "Firebase App Check token is invalid.", so App Check is
enforced for Firebase AI Logic on this project.

Daily limits reset at midnight Pacific time (https://aistudio.google.com/docs/rate-limits).

## The order the app uses

The model with the largest daily limit goes first: `model_read_cloud`, `model_long` and `model_copy` are
`gemini-3.5-flash-lite`, and `model_step_down` is `gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-3.8-flash`. The second
reader is `gemini-4-hydrogen`, a different model from the one that drafts. It is not `gemini-3.8-flash`, because that
model failed every call on this afternoon (three HTTP 503 answers with a valid token, and HTTP 500 "high demand" earlier
the same day) while the other two answered in the same project with the same token.

## Live Remote Config

Published with `firebase deploy --only remoteconfig` from `firebase/` and read back with `firebase remoteconfig:get`:
version 3, 17 Nov 2026 4:57 PM (UTC -05:00). `cloud_enabled` default `false`, on only under the condition
`cloud_allow_region` (`device.country in ['us', 'ca', 'au', 'nz', 'jm']`); the model keys hold the order above.
Version 2 (4:53 PM) had `gemini-3.8-flash` as the second reader; version 1 (4:33 PM, the kit lane) had hydrogen first.
