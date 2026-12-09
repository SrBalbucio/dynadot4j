# Dynadot API Watch

This directory stores the normalized baselines used to detect changes in the Dynadot API documentation.

The Woodpecker pipeline `.woodpecker/dynadot-api-watch.yml` runs on the `dynadot-api-watch` cron event and on manual runs. It fetches the current Dynadot API documentation, normalizes it, compares it with the tracked baseline, and then runs the unit test suite.

## Where The Contract Lives

The per-command contract is **no longer inlined in the documentation HTML**. The page is a Nuxt SPA that fetches it client-side, so scraping the HTML only captures the prose sections. The watcher therefore monitors the JSON endpoint the SPA calls:

```
https://www.dynadot.com/dynadot-vue-api/dynadot-service/api-document-data-api?command=get_api_command_info_data&apiVersion=2.0.0&lang=en
```

The endpoint wraps the contract in `data.data` and returns `commonCommand` plus `webhookCommand`. It requires a `Referer` header (`https://www.dynadot.com/domain/api-document`); requests without it receive HTTP 403.

## Two Baselines (JSON and HTML)

The watcher detects the payload format on every run and compares against the matching baseline:

| Payload | Baseline | Contents |
| --- | --- | --- |
| JSON | `latest.normalized` | Full machine-readable command contract (`commonCommand`, parameters, response demos, error lists). |
| HTML | `latest.normalized.html` | Normalized text of the documentation page (general docs, auth, rate limits, webhooks, sandbox). |

The first line of every normalized file records the source format (`SOURCE: json` / `SOURCE: html`), so a format switch shows up as a single line rather than a spurious full-file change.

The JSON normalization (`scripts/normalize-dynadot-contract.py`) extracts the contract from the endpoint envelope and masks the values that change on every response — the live epoch timestamps embedded in the response demos and the XML declaration variations (`standalone="no"`, trailing newline). Only real schema changes survive the diff.

The HTML normalization (`scripts/normalize-dynadot-html.py`) strips Nuxt bundles, asset hashes, UUIDs, and timestamps. It prefers the `<main>` region, which excludes navigation, promo banners, and the footer.

> The **Change Log History** section of the HTML page is rendered from
> `...&command=get_api_changlog_info_data`, which answers HTTP 200 with
> `{"code":500,"msg":"Retrieving the change log is not supported when not logged into an account."}`.
> The section is therefore empty for an anonymous watcher and cannot be baselined.

## Configure Woodpecker

Create a Woodpecker cron named `dynadot-api-watch`. A daily or twice-daily schedule is enough while the Dynadot API v2.0.0 remains in beta.

Optional environment variables:

- `DYNADOT_API_SPEC_URL`: source URL to monitor. Defaults to the `api-document-data-api` command contract endpoint above.
- `DYNADOT_API_REFERER`: `Referer` header sent with the request. Defaults to `https://www.dynadot.com/domain/api-document`.
- `DYNADOT_API_BASELINE`: JSON baseline path. Defaults to `docs/dynadot-api/latest.normalized`.
- `DYNADOT_API_BASELINE_HTML`: HTML baseline path. Defaults to `docs/dynadot-api/latest.normalized.html`.
- `DYNADOT_API_WORK_DIR`: output directory for the latest fetched artifacts. Defaults to `target/dynadot-api-watch`.

Optional Woodpecker secret:

- `discord_webhook_url`: Discord webhook URL used by the notification steps.

The pipeline sends a Discord message when the watch passes and another when the watch or tests fail.

## Update The Baseline

When the pipeline detects a change, inspect the diff, update the SDK if needed, and then refresh the accepted baseline locally:

```bash
scripts/watch-dynadot-api.sh --update-baseline
```

The command refreshes the baseline for the payload format that was actually fetched. Commit the updated baseline (`docs/dynadot-api/latest.normalized` or `docs/dynadot-api/latest.normalized.html`) together with any SDK changes.

The baselines are pinned to LF in `.gitattributes` because the watcher compares them byte-for-byte; a CRLF checkout would produce a false diff.

## Exit Codes

- `0`: the fetched documentation matches the tracked baseline.
- `1`: the documentation changed; review the diff before updating the baseline.
- `2`: the watcher could not run (missing command, baseline absent, unusable payload).

If Dynadot publishes a stable OpenAPI endpoint, set `DYNADOT_API_SPEC_URL` to that URL.
