// A pretend language model for tests. No real model, no network, no cost.
//
// It speaks the same protocol as OpenAI's "chat completions" with streaming:
// the answer is sent a word at a time, each as a line starting "data:", and
// the stream ends with "data: [DONE]". The answer is always
// "You said: <the caller's last line>. धन्यवाद, goodbye." so tests know what to
// expect, and it includes Hindi letters to prove they survive the trip.
//
// Run on its own:  node tests/mock-llm.mjs 9911
// Or from a test:  import { startMock } from "./mock-llm.mjs"

import { createServer } from "node:http";
import { fileURLToPath } from "node:url";

export function answerFor(messages) {
  const last = [...(messages || [])].reverse().find((m) => m.role === "user");
  return `You said: ${last ? last.content : "nothing"}. धन्यवाद, goodbye.`;
}

// gapMs: the pause between words, so a test can tell "arrived word by word"
// from "arrived all at once".
// A request may carry "mock_think_ms": how long to wait before the first word,
// the way a real model thinks for a few hundred milliseconds.
export function startMock({ port = 0, gapMs = 40, key = "mock-upstream-key" } = {}) {
  // What the mock was sent, so tests can check what reached it.
  const seen = [];
  const server = createServer((req, res) => {
    const authorised = req.headers.authorization === `Bearer ${key}`;
    if (req.method === "GET" && req.url === "/v1/models") {
      res.writeHead(200, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ object: "list", data: [{ id: "mock-model", object: "model" }] }));
    }
    if (req.method !== "POST" || req.url !== "/v1/chat/completions") {
      res.writeHead(404, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ error: { message: "Not found" } }));
    }
    let raw = "";
    req.on("data", (c) => (raw += c));
    req.on("end", async () => {
      const body = JSON.parse(raw || "{}");
      seen.push({ authorization: req.headers.authorization, model: body.model, stream: body.stream });
      if (!authorised) {
        res.writeHead(401, { "Content-Type": "application/json" });
        return res.end(JSON.stringify({ error: { message: "Wrong upstream key" } }));
      }
      const answer = answerFor(body.messages);
      if (!body.stream) {
        res.writeHead(200, { "Content-Type": "application/json" });
        return res.end(JSON.stringify({
          id: "mock-1", object: "chat.completion", model: body.model,
          choices: [{ index: 0, message: { role: "assistant", content: answer }, finish_reason: "stop" }],
        }));
      }
      res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" });
      if (body.mock_think_ms) await new Promise((r) => setTimeout(r, body.mock_think_ms));
      res.flushHeaders();
      const chunk = (delta, finish = null) =>
        `data: ${JSON.stringify({
          id: "mock-1", object: "chat.completion.chunk", model: body.model,
          choices: [{ index: 0, delta, finish_reason: finish }],
        })}\n\n`;
      res.write(chunk({ role: "assistant", content: "" }));
      const words = answer.split(/(?<= )/);
      for (const word of words) {
        if (res.destroyed) return;
        res.write(chunk({ content: word }));
        await new Promise((r) => setTimeout(r, gapMs));
      }
      res.write(chunk({}, "stop"));
      res.end("data: [DONE]\n\n");
    });
  });
  return new Promise((resolve) => {
    server.listen(port, "127.0.0.1", () => {
      resolve({
        port: server.address().port,
        seen,
        stop: () => new Promise((r) => { server.closeAllConnections?.(); server.close(r); }),
      });
    });
  });
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const mock = await startMock({ port: Number(process.argv[2]) || 9911 });
  console.log(`Mock language model on http://127.0.0.1:${mock.port}/v1`);
}
