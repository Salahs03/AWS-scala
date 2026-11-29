const button = document.getElementById("give-name");
const panel = document.getElementById("response");

button.addEventListener("click", async () => {
  const start = performance.now();
  const response = await fetch("/api/name");
  const data = await response.json();
  const durationMs = Math.round(performance.now() - start);
  const requestId = response.headers.get("X-Request-Id");

  panel.textContent = [
    data.name,
    `Status: ${response.status} ${response.statusText}`,
    `Time: ${durationMs} ms`,
    `Request ID: ${requestId}`,
  ].join("\n");
});
const serverButton = document.getElementById("which-server");
const serverPanel = document.getElementById("server-response");

serverButton.addEventListener("click", async () => {
  serverPanel.textContent = "Checking...";

  try {
    const response = await fetch("/api/whoami");

    if (!response.ok) {
      throw new Error(`Request failed: HTTP ${response.status}`);
    }

    const data = await response.json();

    serverPanel.textContent = [
      `Server: ${data.serverId}`,
      `Availability Zone: ${data.availabilityZone}`,
    ].join("\n");
  } catch (error) {
    serverPanel.textContent = `Could not get server identity: ${error.message}`;
  }
});
const messageInput = document.getElementById("message-text");
const sendButton = document.getElementById("send-message");
const readButton = document.getElementById("read-message");
const queuePanel = document.getElementById("queue-response");

async function makeQueueRequest(path, body) {
  sendButton.disabled = true;
  readButton.disabled = true;
  queuePanel.textContent = "Working...";

  const start = performance.now();

  try {
    const options = {
      method: "POST",
    };

    if (body !== undefined) {
      options.headers = {
        "Content-Type": "application/json",
      };
      options.body = JSON.stringify(body);
    }

    const response = await fetch(path, options);

    const result =
      response.status === 204
        ? "No message received."
        : await response.text();

    const durationMs = Math.round(performance.now() - start);
    const requestId = response.headers.get("X-Request-Id");

    queuePanel.textContent = [
      `Status: ${response.status} ${response.statusText}`,
      result,
      `Time: ${durationMs} ms`,
      `Request ID: ${requestId}`,
    ].join("\n");
  } catch (error) {
    queuePanel.textContent =
      `Could not complete the request: ${error.message}`;
  } finally {
    sendButton.disabled = false;
    readButton.disabled = false;
  }
}

sendButton.addEventListener("click", () => {
  makeQueueRequest("/api/messages", {
    text: messageInput.value,
  });
});

readButton.addEventListener("click", () => {
  makeQueueRequest("/api/messages/receive");
});

const noteId = document.getElementById("note-id");
const noteText = document.getElementById("note-text");
const notePanel = document.getElementById("note-response");
const saveNoteButton = document.getElementById("save-note");
const getNoteButton = document.getElementById("get-note");

async function noteRequest(method) {
  const id = noteId.value.trim();
  if (!/^[a-z0-9-]{1,64}$/.test(id)) {
    notePanel.textContent = "Use 1-64 lowercase letters, digits or hyphens for the note ID.";
    return;
  }
  saveNoteButton.disabled = getNoteButton.disabled = true;
  try {
    const options = { method };
    if (method === "PUT") {
      options.headers = { "Content-Type": "application/json" };
      options.body = JSON.stringify({ text: noteText.value });
    }
    const response = await fetch(`/api/notes/${encodeURIComponent(id)}`, options);
    const data = await response.json();
    if (response.ok && method === "GET") noteText.value = data.text;
    notePanel.textContent = [
      `Status: ${response.status}`,
      response.ok ? `Note: ${data.id}\nSaved: ${data.savedAt}\n${data.text}` : data.error.message,
      `Request ID: ${response.headers.get("X-Request-Id")}`,
    ].join("\n");
  } catch (error) {
    notePanel.textContent = `Could not access note: ${error.message}`;
  } finally {
    saveNoteButton.disabled = getNoteButton.disabled = false;
  }
}
saveNoteButton.addEventListener("click", () => noteRequest("PUT"));
getNoteButton.addEventListener("click", () => noteRequest("GET"));

// Guestbook text is rendered as text, never interpreted as HTML.
const guestbookStatus = document.getElementById("guestbook-status");
const guestbookEntries = document.getElementById("guestbook-entries");
async function showGuestbook() {
  const response = await fetch("/api/guestbook?limit=20");
  const data = await response.json();
  if (!response.ok) throw new Error(data.error?.message || "Unable to load guestbook");
  guestbookEntries.replaceChildren();
  for (const entry of data.entries) {
    const item = document.createElement("li");
    item.textContent = `${entry.name}: ${entry.message} (${entry.createdAt})`;
    guestbookEntries.appendChild(item);
  }
  guestbookStatus.textContent = data.entries.length ? "Latest entries loaded." : "No entries yet.";
}
document.getElementById("show-guestbook").addEventListener("click", async () => {
  try { await showGuestbook(); }
  catch (error) { guestbookStatus.textContent = error.message; }
});
document.getElementById("sign-guestbook").addEventListener("click", async (event) => {
  event.target.disabled = true;
  for (const field of ["name", "message"]) document.getElementById(`guestbook-${field}-error`).textContent = "";
  try {
    const response = await fetch("/api/guestbook", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: document.getElementById("guestbook-name").value,
        message: document.getElementById("guestbook-message").value })
    });
    const data = await response.json();
    if (!response.ok) {
      for (const field of ["name", "message"]) {
        document.getElementById(`guestbook-${field}-error`).textContent = data.error?.fields?.[field] || "";
      }
      throw new Error(data.error?.message || "Unable to sign guestbook");
    }
    document.getElementById("guestbook-message").value = "";
    guestbookStatus.textContent = "Entry saved.";
    try { await showGuestbook(); }
    catch (_) { guestbookStatus.textContent = "Entry saved. Refresh the entries to see it."; }
  } catch (error) { guestbookStatus.textContent = error.message; }
  finally { event.target.disabled = false; }
});
