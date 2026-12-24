// GaGa Chat website — Firebase Analytics (GA4 web stream).
// Analytics is loaded only after an explicit opt-in on this browser.
const firebaseConfig = {
  apiKey: "AIzaSyBv55iLjzk5QS1QbE4uvmPhyIXnGlucnhs",
  authDomain: "oumaga-chat-app.firebaseapp.com",
  projectId: "oumaga-chat-app",
  storageBucket: "oumaga-chat-app.firebasestorage.app",
  messagingSenderId: "685284450078",
  appId: "1:685284450078:web:cb747f3b18b127baa5730f",
  measurementId: "G-HR31CYJ6EQ"
};

const CONSENT_KEY = "gaga.analyticsConsent.v1";
const style = document.createElement("style");
style.textContent = `
#gaga-analytics-banner{position:fixed;z-index:1000;left:16px;right:16px;bottom:16px;max-width:760px;margin:auto;padding:18px 20px;border:1px solid #dfe9e2;border-radius:16px;background:#fff;color:#102018;box-shadow:0 12px 40px rgba(0,0,0,.22);font:14px/1.5 system-ui,sans-serif}
#gaga-analytics-banner p{margin:0 0 12px}
#gaga-analytics-banner .gaga-actions{display:flex;gap:10px;flex-wrap:wrap}
#gaga-analytics-banner button,#gaga-analytics-settings{border:1px solid #00c300;border-radius:999px;padding:9px 15px;font:600 13px system-ui,sans-serif;cursor:pointer}
#gaga-analytics-banner button[data-choice="accept"]{background:#00c300;color:#001500}
#gaga-analytics-banner button[data-choice="reject"],#gaga-analytics-settings{background:#fff;color:#00c300}
#gaga-analytics-settings{position:fixed;z-index:999;right:14px;bottom:14px;box-shadow:0 3px 12px rgba(0,0,0,.12)}
@media(prefers-color-scheme:dark){#gaga-analytics-banner{background:#111b14;color:#edf5ef;border-color:#33483a}#gaga-analytics-banner button[data-choice="reject"],#gaga-analytics-settings{background:#111b14;color:#e0ffe0}}
`;
document.head.appendChild(style);

let analyticsStarted = false;
async function startAnalytics() {
  if (analyticsStarted || !window.isSecureContext) return;
  try {
    const [{ initializeApp }, { getAnalytics, isSupported }] = await Promise.all([
      import("https://www.gstatic.com/firebasejs/13.4.0/firebase-app.js"),
      import("https://www.gstatic.com/firebasejs/13.4.0/firebase-analytics.js")
    ]);
    if (!(await isSupported())) return;
    const app = initializeApp(firebaseConfig);
    getAnalytics(app);
    analyticsStarted = true;
  } catch (error) {
    // Analytics must never prevent the public site from rendering.
    console.warn("GaGa website analytics unavailable:", error);
  }
}

function renderConsent() {
  const existing = document.getElementById("gaga-analytics-banner");
  if (existing) existing.remove();
  const banner = document.createElement("section");
  banner.id = "gaga-analytics-banner";
  banner.setAttribute("role", "dialog");
  banner.setAttribute("aria-label", "Analytics preferences");
  banner.innerHTML = `
    <p><strong>Help improve GaGa Chat.</strong> With your permission, Firebase Analytics measures website visits and interactions. It may process browser/device details and approximate location. It does not read your chats or account credentials. You can reject or change this choice later. See our <a href="/privacy">Privacy Policy</a>.</p>
    <div class="gaga-actions">
      <button type="button" data-choice="accept">Accept analytics</button>
      <button type="button" data-choice="reject">Reject analytics</button>
    </div>`;
  banner.addEventListener("click", async event => {
    const choice = event.target?.dataset?.choice;
    if (!choice) return;
    try { localStorage.setItem(CONSENT_KEY, choice); } catch (_) {}
    banner.remove();
    if (choice === "accept") await startAnalytics();
  });
  document.body.appendChild(banner);
}

const settings = document.createElement("button");
settings.id = "gaga-analytics-settings";
settings.type = "button";
settings.textContent = "Privacy settings";
settings.addEventListener("click", renderConsent);
document.body.appendChild(settings);

let savedChoice = null;
try { savedChoice = localStorage.getItem(CONSENT_KEY); } catch (_) {}
if (savedChoice === "accept") {
  startAnalytics();
} else if (savedChoice !== "reject") {
  renderConsent();
}
