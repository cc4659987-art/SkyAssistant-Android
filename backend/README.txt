SkyAssistant backend: set up from your phone's browser (Cloudflare dashboard)

Before you start: choose a model provider whose terms and age requirement you meet,
and create an API key there. Usage may cost money. Do not send the key in chat.

1. dash.cloudflare.com > Workers & Pages > Create Worker. Deploy, then "Edit code",
   replace everything with the contents of worker.js, and Deploy.
2. Storage & Databases > KV > create a namespace. In the Worker's Settings > Bindings,
   add a KV binding named USAGE.
3. Settings > Variables and Secrets:
     PROVIDER       anthropic   or   openai   (any OpenAI-compatible API)
     MODEL          the exact model identifier from your provider
     BASE_URL       only for a non-default compatible API
     DAILY_LIMIT    for example 200
     API_KEY        (Secret) your provider key
     DEVICE_TOKENS  (Secret) a long random text you make up, e.g. from: openssl rand -hex 24
4. In the app: Settings > AI server address = the Worker's https address,
   Device token = the same random text. Then tap "Cloud AI allowed".

To revoke a phone, change DEVICE_TOKENS. The daily limit is approximate.
Test on a computer or Termux with Node: node test.mjs
