# Running it yourself

You need an Android phone, a computer with Node.js and Android Studio, a Bolna account with an Indian virtual number, and a free Cloudflare account. Nothing secret is in this repo: keys live in a `.env` file that is never committed.

1. Copy `.env.example` to `.env` and fill in your Bolna key and virtual number. Make up a long random `APP_TOKEN`.
2. Set up the assistant: `node agent/setup.mjs`
3. Check the rules: `node tests/verdict-dryrun.mjs`
4. Deploy the server. From `server/`: create a store with `npx wrangler kv namespace create CALLS`, put its id in `wrangler.toml`, run `npx wrangler deploy`, then `npx wrangler secret put BOLNA_API_KEY` and `npx wrangler secret put APP_TOKEN`. Put the address it gives you in `.env` as `SERVER_URL`.
5. Build and install the app. From `android/`: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
6. Open the app and follow the setup screen.

That gives you everything except the live conversation, with the assistant's replies coming from Bolna's own model. To add the live conversation:

1. From `server/`: `npx wrangler secret put LLM_PROXY_TOKEN` (make up a long random string) and `npx wrangler secret put UPSTREAM_API_KEY` (a key for the model provider; `wrangler.toml` points at Groq, which has a free tier), then deploy again.
2. In Bolna's dashboard: Settings, Integrations, LLM, Custom LLM, Add model. Model name the same as `UPSTREAM_MODEL` in `wrangler.toml`, endpoint URL your server's address followed by `/llm/v1`, API key the `LLM_PROXY_TOKEN` you made up.
3. Put the same endpoint URL in `.env` as `LIVE_LLM_URL`, the model name as `LIVE_LLM_MODEL`, and run `node agent/setup.mjs`.
4. Rebuild and install the app. To switch it off again, empty `LIVE_LLM_URL` and run `node agent/setup.mjs`.

To try the assistant from a browser without a phone call, run `node server/server.mjs` and open `http://127.0.0.1:8787/test`. With the phone plugged in, `adb reverse tcp:8787 tcp:8787` lets the app use that laptop server too.
